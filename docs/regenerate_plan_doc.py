from pathlib import Path
from docx import Document
from docx.shared import Inches, Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn

BASE = Path(r'D:/ai-projectssmartops-agent/docs')
MD_PATH = BASE / 'smartops_progress_plan_2026-07-05.md'
DOCX_PATH = BASE / 'smartops_progress_plan_2026-07-05.docx'

lines = MD_PATH.read_text(encoding='utf-8-sig').splitlines()

def set_run_fonts(run, ascii_font='Calibri', east_asia_font='Microsoft YaHei'):
    run.font.name = ascii_font
    rPr = run._element.get_or_add_rPr()
    rFonts = rPr.rFonts
    if rFonts is None:
        rFonts = OxmlElement('w:rFonts')
        rPr.append(rFonts)
    rFonts.set(qn('w:ascii'), ascii_font)
    rFonts.set(qn('w:hAnsi'), ascii_font)
    rFonts.set(qn('w:eastAsia'), east_asia_font)


def style_font(style, size, color=None, bold=None):
    style.font.name = 'Calibri'
    style.font.size = Pt(size)
    if color:
        style.font.color.rgb = RGBColor.from_string(color)
    if bold is not None:
        style.font.bold = bold
    rFonts = style._element.rPr.rFonts
    if rFonts is None:
        rFonts = OxmlElement('w:rFonts')
        style._element.rPr.append(rFonts)
    rFonts.set(qn('w:ascii'), 'Calibri')
    rFonts.set(qn('w:hAnsi'), 'Calibri')
    rFonts.set(qn('w:eastAsia'), 'Microsoft YaHei')


def add_plain_paragraph(doc, text, style='Normal', align=None, size=None, bold=None, italic=None, space_after=6):
    p = doc.add_paragraph(style=style)
    if align is not None:
        p.alignment = align
    if space_after is not None:
        p.paragraph_format.space_after = Pt(space_after)
    run = p.add_run(text)
    set_run_fonts(run)
    if size:
        run.font.size = Pt(size)
    if bold is not None:
        run.bold = bold
    if italic is not None:
        run.italic = italic
    return p


doc = Document()
section = doc.sections[0]
section.top_margin = Inches(1)
section.bottom_margin = Inches(1)
section.left_margin = Inches(1)
section.right_margin = Inches(1)
section.header_distance = Inches(0.49)
section.footer_distance = Inches(0.49)

style_font(doc.styles['Normal'], 11)
style_font(doc.styles['Title'], 22, '1F4D78', True)
style_font(doc.styles['Heading 1'], 16, '2E74B5', True)
style_font(doc.styles['Heading 2'], 13, '2E74B5', True)
style_font(doc.styles['Heading 3'], 12, '1F4D78', True)

add_plain_paragraph(doc, 'SmartOps 企业智能运营 Agent 平台', style='Title', align=WD_ALIGN_PARAGRAPH.CENTER, bold=True, space_after=3)
add_plain_paragraph(doc, '详细开发计划书（含当前开发进度）', align=WD_ALIGN_PARAGRAPH.CENTER, size=15, bold=True, space_after=3)
add_plain_paragraph(doc, '版本：v1.1    日期：2026-07-05    状态基线：当前仓库实际代码进度', align=WD_ALIGN_PARAGRAPH.CENTER, italic=True, space_after=8)

table = doc.add_table(rows=1, cols=4)
table.style = 'Table Grid'
headers = ['维度', '当前结论', '完成度判断', '说明']
rows = [
    ['基础架构', '已稳定', '高', 'Spring Boot + JWT + MyBatis + MySQL 主链路可持续迭代'],
    ['Agent 对话', '已可用', '高', '同步对话、工具调用、澄清恢复已跑通'],
    ['RAG', '基础版完成', '中', '检索、索引、引用已具备，生产链路未完整'],
    ['前端', '演示版完成', '中', '单页可登录、聊天、看步骤、取消、重连'],
]
for i, text in enumerate(headers):
    cell = table.rows[0].cells[i]
    cell.text = ''
    p = cell.paragraphs[0]
    r = p.add_run(text)
    set_run_fonts(r)
    r.bold = True
for row_data in rows:
    row = table.add_row().cells
    for i, text in enumerate(row_data):
        row[i].text = ''
        p = row[i].paragraphs[0]
        r = p.add_run(text)
        set_run_fonts(r)
        r.font.size = Pt(10.5)

doc.add_paragraph('')

for raw in lines:
    line = raw.strip()
    if not line or line == '---':
        continue
    if line.startswith('# '):
        # skip markdown title duplicated by custom title block
        continue
    if line.startswith('## '):
        add_plain_paragraph(doc, line[3:].strip(), style='Heading 1', space_after=6)
        continue
    if line.startswith('### '):
        add_plain_paragraph(doc, line[4:].strip(), style='Heading 2', space_after=6)
        continue
    if line.startswith('- [x] '):
        add_plain_paragraph(doc, '已完成：' + line[6:].strip(), space_after=4)
        doc.paragraphs[-1].paragraph_format.left_indent = Inches(0.25)
        continue
    if line.startswith('- [ ] '):
        add_plain_paragraph(doc, '待完成：' + line[6:].strip(), space_after=4)
        doc.paragraphs[-1].paragraph_format.left_indent = Inches(0.25)
        continue
    if line.startswith('- '):
        add_plain_paragraph(doc, '— ' + line[2:].strip(), space_after=4)
        doc.paragraphs[-1].paragraph_format.left_indent = Inches(0.25)
        continue
    add_plain_paragraph(doc, line.replace('  ', ' '), space_after=6)

footer = doc.sections[0].footer.paragraphs[0]
footer.alignment = WD_ALIGN_PARAGRAPH.RIGHT
r = footer.add_run('第 1 页')
set_run_fonts(r)
r.font.size = Pt(9)

for p in doc.paragraphs:
    for r in p.runs:
        set_run_fonts(r)

doc.save(DOCX_PATH)
print(DOCX_PATH)
