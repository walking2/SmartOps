package com.smartops.agent.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartops.agent.domain.AgentChatStep;
import com.smartops.agent.dto.AgentStreamEvent;
import com.smartops.agent.mapper.AgentChatStepMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 流式事件服务。
 *
 * 设计目标：
 * 1. 正常情况下先持久化事件，再推送给在线客户端，便于断线重连回放。
 * 2. 即使事件表不存在或数据库临时异常，也不能让整轮流式对话完全静默。
 *    这时降级为“只推送、不落库”，实时会话继续可用，但重连回放能力会暂时失效。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentChatStepService {
    /** 流式事件表 Mapper：事件的插入与按 run 回放查询。 */
    private final AgentChatStepMapper stepMapper;
    /** 流式 run 内存注册器：落库后把事件广播给在线连接。 */
    private final AgentChatStreamRegistry streamRegistry;
    /** JSON 序列化器：事件 data 与 payloadJson 字段互转。 */
    private final ObjectMapper objectMapper;

    /**
     * 数据库不可用时，为内存直推事件分配一个临时的负数事件 ID。
     * 这样前端仍然可以区分事件顺序，同时避免与数据库自增主键冲突。
     */
    private final AtomicLong volatileEventId = new AtomicLong(0L);

    /**
     * 发布一条流式事件：先持久化（获得自增 eventId），再推送给在线客户端。
     *
     * 事务边界：使用 REQUIRES_NEW 独立事务，保证每条事件立即提交、
     * 重连回放马上可见，且不受外层业务事务回滚影响。
     *
     * @param event  待发布的事件（发布后会被填充 eventId 与 timestamp）
     * @param userId 事件归属用户 ID（用于重连时的归属校验）
     * @return 填充完元数据的同一事件对象
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AgentStreamEvent publish(AgentStreamEvent event, Long userId) {
        try {
            AgentChatStep step = new AgentChatStep();
            step.setRunId(event.getRunId());
            step.setSessionId(event.getConversationId());
            step.setUserId(userId);
            step.setStepId(event.getStepId());
            step.setEventType(event.getEventType());
            step.setStepType(event.getStepType());
            step.setTitle(event.getTitle());
            step.setStatus(event.getStatus());
            step.setMessage(event.getMessage());
            step.setCostTimeMs(toInt(event.getCostTimeMs()));
            step.setPayloadJson(toJson(event.getData()));
            stepMapper.insert(step);

            // 数据库自增主键即事件 ID，天然保证同一 run 内事件有序
            event.setEventId(step.getId());
            ensureTimestamp(event);
            streamRegistry.publish(event.getRunId(), event);
            return event;
        } catch (DataAccessException exception) {
            // 降级分支：落库失败时只做内存直推，实时会话不中断，但该事件无法回放
            log.error("Failed to persist stream event, fallback to live-only delivery. runId={}, eventType={}, stepId={}",
                    event.getRunId(), event.getEventType(), event.getStepId(), exception);
            assignVolatileEventMetadata(event);
            streamRegistry.publish(event.getRunId(), event);
            return event;
        }
    }

    /**
     * 回放指定 run 中某事件游标之后的历史事件（断线重连补发用）。
     *
     * @param runId        run 标识
     * @param afterEventId 事件游标，只返回 eventId 大于该值的事件
     * @return 按 eventId 升序的事件列表；存储不可用时降级返回空列表
     */
    public List<AgentStreamEvent> replay(String runId, long afterEventId) {
        try {
            return stepMapper.selectByRunIdAfterEventId(runId, afterEventId).stream()
                    .map(this::fromStep)
                    .toList();
        } catch (DataAccessException exception) {
            log.warn("Replay skipped because stream event storage is unavailable. runId={}, afterEventId={}",
                    runId, afterEventId, exception);
            return List.of();
        }
    }

    /**
     * 查询 run 归属的用户 ID（重连/取消时做归属校验）。
     *
     * @param runId run 标识
     * @return 归属用户 ID；run 不存在或存储不可用时返回 null
     */
    public Long findRunUserId(String runId) {
        try {
            return stepMapper.selectRunUserId(runId);
        } catch (DataAccessException exception) {
            log.warn("Cannot resolve run owner because stream event storage is unavailable. runId={}", runId, exception);
            return null;
        }
    }

    /**
     * 查询 run 所属的会话 ID。
     *
     * @param runId run 标识
     * @return 会话 ID；run 不存在或存储不可用时返回 null
     */
    public String findConversationId(String runId) {
        try {
            return stepMapper.selectSessionIdByRunId(runId);
        } catch (DataAccessException exception) {
            log.warn("Cannot resolve conversation ID because stream event storage is unavailable. runId={}", runId, exception);
            return null;
        }
    }

    /** 把数据库中的事件记录还原为可推送的流式事件对象。 */
    private AgentStreamEvent fromStep(AgentChatStep step) {
        AgentStreamEvent event = new AgentStreamEvent();
        event.setEventId(step.getId());
        event.setTimestamp(System.currentTimeMillis());
        event.setRunId(step.getRunId());
        event.setConversationId(step.getSessionId());
        event.setStepId(step.getStepId());
        event.setEventType(step.getEventType());
        event.setStepType(step.getStepType());
        event.setTitle(step.getTitle());
        event.setStatus(step.getStatus());
        event.setMessage(step.getMessage());
        event.setCostTimeMs(step.getCostTimeMs() == null ? null : step.getCostTimeMs().longValue());
        event.setData(fromJson(step.getPayloadJson()));
        return event;
    }

    /** 降级场景下为事件分配负数临时 ID 并补齐时间戳。 */
    private void assignVolatileEventMetadata(AgentStreamEvent event) {
        event.setEventId(volatileEventId.decrementAndGet());
        ensureTimestamp(event);
    }

    /** 事件缺少时间戳时补当前时间。 */
    private void ensureTimestamp(AgentStreamEvent event) {
        if (event.getTimestamp() == null) {
            event.setTimestamp(System.currentTimeMillis());
        }
    }

    /** 事件附加数据序列化为 JSON 字符串（null 兜底为空对象）。 */
    private String toJson(Map<String, Object> data) {
        try {
            return objectMapper.writeValueAsString(data == null ? Map.of() : data);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to serialize stream event payload", exception);
        }
    }

    /** JSON 字符串反序列化为事件附加数据（空串兜底为空 Map）。 */
    private Map<String, Object> fromJson(String payloadJson) {
        if (payloadJson == null || payloadJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(payloadJson, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Failed to deserialize stream event payload", exception);
        }
    }

    /** 耗时 Long 转 Integer 落库，负值归零、超上限截断，避免溢出。 */
    private Integer toInt(Long value) {
        if (value == null) {
            return null;
        }
        return (int) Math.min(Math.max(value, 0L), Integer.MAX_VALUE);
    }
}
