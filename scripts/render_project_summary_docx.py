#!/usr/bin/env python3
"""Render docs/项目总结.md into a clean, shareable DOCX."""
import re, sys
from pathlib import Path
from docx import Document
from docx.shared import Pt, Cm, RGBColor, Emu
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_LINE_SPACING, WD_BREAK
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.section import WD_SECTION
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.enum.text import WD_COLOR_INDEX

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / 'docs' / '项目总结.md'
OUT = ROOT / 'docs' / '项目总结.docx'

GREEN = RGBColor(0x1F, 0x7A, 0x55)
DARK = RGBColor(0x13, 0x1B, 0x17)
GRAY = RGBColor(0x5E, 0x6E, 0x65)
GOLD = RGBColor(0x9A, 0x6C, 0x1E)
LIGHT = RGBColor(0x7A, 0x8A, 0x80)

def set_cn_font(run, name='PingFang SC', size=None, bold=None, color=None, italic=None, mono=False):
    if mono:
        run.font.name = 'Menlo'
        run._element.rPr.rFonts.set(qn('w:eastAsia'), 'Menlo')
    else:
        run.font.name = name
        run._element.rPr.rFonts.set(qn('w:eastAsia'), 'PingFang SC')
    if size is not None:
        run.font.size = Pt(size)
    if bold is not None:
        run.bold = bold
    if color is not None:
        run.font.color.rgb = color
    if italic is not None:
        run.italic = italic

def shade(cell, hex_fill):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement('w:shd')
    shd.set(qn('w:val'), 'clear')
    shd.set(qn('w:color'), 'auto')
    shd.set(qn('w:fill'), hex_fill)
    tcPr.append(shd)

def set_cell_margins(cell, top=80, bottom=80, left=110, right=110):
    tcPr = cell._tc.get_or_add_tcPr()
    mar = OxmlElement('w:tcMar')
    for k, v in [('top', top), ('left', left), ('bottom', bottom), ('right', right)]:
        el = OxmlElement('w:' + k)
        el.set(qn('w:w'), str(v)); el.set(qn('w:type'), 'dxa')
        mar.append(el)
    tcPr.append(mar)

def para_shading(par, hex_fill):
    pPr = par._p.get_or_add_pPr()
    shd = OxmlElement('w:shd')
    shd.set(qn('w:val'), 'clear'); shd.set(qn('w:color'), 'auto'); shd.set(qn('w:fill'), hex_fill)
    pPr.append(shd)

def para_border(par, color='D9E5DE', size=8, side='bottom'):
    pPr = par._p.get_or_add_pPr()
    pBdr = pPr.find(qn('w:pBdr'))
    if pBdr is None:
        pBdr = OxmlElement('w:pBdr'); pPr.append(pBdr)
    el = OxmlElement('w:' + side)
    el.set(qn('w:val'), 'single'); el.set(qn('w:sz'), str(size)); el.set(qn('w:space'), '4'); el.set(qn('w:color'), color)
    pBdr.append(el)

def add_page_number(par):
    run = par.add_run()
    fld1 = OxmlElement('w:fldChar'); fld1.set(qn('w:fldCharType'), 'begin')
    instr = OxmlElement('w:instrText'); instr.set(qn('xml:space'), 'preserve'); instr.text = 'PAGE'
    fld2 = OxmlElement('w:fldChar'); fld2.set(qn('w:fldCharType'), 'end')
    run._r.append(fld1); run._r.append(instr); run._r.append(fld2)
    set_cn_font(run, size=8.5, color=LIGHT)

def add_inline(par, text, size=10.5, color=DARK, base_bold=False, base_italic=False):
    # split **bold**, `code`, *italic*
    tokens = re.split(r'(\*\*[^*]+\*\*|`[^`]+`|\*[^*]+\*)', text)
    for tok in tokens:
        if not tok:
            continue
        if tok.startswith('**') and tok.endswith('**') and len(tok) > 4:
            r = par.add_run(tok[2:-2]); set_cn_font(r, size=size, bold=True, color=color, italic=base_italic)
        elif tok.startswith('`') and tok.endswith('`') and len(tok) > 2:
            r = par.add_run(tok[1:-1]); set_cn_font(r, size=size-0.5, bold=False, color=GREEN, italic=False, mono=True)
        elif tok.startswith('*') and tok.endswith('*') and len(tok) > 2:
            r = par.add_run(tok[1:-1]); set_cn_font(r, size=size, bold=base_bold, color=GRAY, italic=True)
        else:
            r = par.add_run(tok); set_cn_font(r, size=size, bold=base_bold, color=color, italic=base_italic)

def setup_styles(doc):
    st = doc.styles['Normal']
    st.font.name = 'PingFang SC'
    st.font.size = Pt(10.5)
    st.font.color.rgb = DARK
    st._element.rPr.rFonts.set(qn('w:eastAsia'), 'PingFang SC')
    st.paragraph_format.line_spacing = 1.55
    st.paragraph_format.space_after = Pt(6)
    for s in ['List Bullet', 'List Number']:
        st2 = doc.styles[s]
        st2.font.name = 'PingFang SC'; st2.font.size = Pt(10.5)
        st2._element.rPr.rFonts.set(qn('w:eastAsia'), 'PingFang SC')

def add_heading(doc, text, level, first=False):
    if level == 1:
        p = doc.add_paragraph()
        p.paragraph_format.space_before = Pt(0); p.paragraph_format.space_after = Pt(2)
        r = p.add_run(text); set_cn_font(r, size=27, bold=True, color=GREEN)
    elif level == 2 and first:
        p = doc.add_paragraph()
        p.paragraph_format.space_before = Pt(0); p.paragraph_format.space_after = Pt(12)
        r = p.add_run(text); set_cn_font(r, size=15.5, bold=False, color=GRAY)
    elif level == 2:
        p = doc.add_paragraph()
        p.paragraph_format.space_before = Pt(18); p.paragraph_format.space_after = Pt(8)
        p.paragraph_format.keep_with_next = True
        r = p.add_run(text); set_cn_font(r, size=16, bold=True, color=GREEN)
        para_border(p, 'D9E5DE', 8)
    else:
        p = doc.add_paragraph()
        p.paragraph_format.space_before = Pt(11); p.paragraph_format.space_after = Pt(4)
        p.paragraph_format.keep_with_next = True
        r = p.add_run(text); set_cn_font(r, size=12, bold=True, color=GOLD)
    return p

def add_table(doc, rows):
    ncols = max(len(r) for r in rows)
    table = doc.add_table(rows=0, cols=ncols)
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    table.autofit = True
    # borders
    tbl = table._tbl
    tblPr = tbl.tblPr
    borders = OxmlElement('w:tblBorders')
    for edge in ['top', 'left', 'bottom', 'right', 'insideH', 'insideV']:
        el = OxmlElement('w:' + edge)
        el.set(qn('w:val'), 'single'); el.set(qn('w:sz'), '4'); el.set(qn('w:space'), '0'); el.set(qn('w:color'), 'DCE6E0')
        borders.append(el)
    tblPr.append(borders)
    for i, row in enumerate(rows):
        cells = table.add_row().cells
        for j in range(ncols):
            text = row[j] if j < len(row) else ''
            cell = cells[j]
            set_cell_margins(cell)
            cell.text = ''
            p = cell.paragraphs[0]
            p.paragraph_format.space_after = Pt(2)
            p.paragraph_format.line_spacing = 1.35
            if i == 0:
                shade(cell, '1F7A55')
                add_inline(p, text, size=9.5, color=RGBColor(0xFF, 0xFF, 0xFF), base_bold=True)
            else:
                if i % 2 == 0:
                    shade(cell, 'F5F9F7')
                add_inline(p, text, size=9.3, color=DARK)
    # spacing after table
    p = doc.add_paragraph(); p.paragraph_format.space_after = Pt(2)
    p.paragraph_format.line_spacing = 0.8
    return table

def add_quote(doc, text):
    p = doc.add_paragraph()
    p.paragraph_format.left_indent = Cm(0.6)
    p.paragraph_format.right_indent = Cm(0.6)
    p.paragraph_format.space_before = Pt(4); p.paragraph_format.space_after = Pt(6)
    para_shading(p, 'F2F8F5')
    add_inline(p, text, size=10.8, color=GREEN, base_italic=True)

def add_code_block(doc, lines):
    table = doc.add_table(rows=1, cols=1)
    table.alignment = WD_TABLE_ALIGNMENT.CENTER
    cell = table.cell(0, 0)
    shade(cell, 'F4F7F5')
    set_cell_margins(cell, 140, 140, 180, 180)
    cell.text = ''
    p = cell.paragraphs[0]
    p.paragraph_format.line_spacing = 1.12
    p.paragraph_format.space_after = Pt(0)
    for i, line in enumerate(lines):
        if i:
            p.add_run().add_break()
        r = p.add_run(line if line else ' ')
        set_cn_font(r, size=8.2, color=RGBColor(0x2B, 0x3A, 0x33), mono=True)
    doc.add_paragraph().paragraph_format.space_after = Pt(2)

def add_image(doc, path, alt):
    p = doc.add_paragraph(); p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(10); p.paragraph_format.space_after = Pt(2)
    run = p.add_run()
    run.add_picture(str(path), width=Cm(14.2))
    # soft shadow not available; add border via inline? skip

def main():
    text = SRC.read_text(encoding='utf-8')
    lines = text.splitlines()
    doc = Document()
    setup_styles(doc)
    sec = doc.sections[0]
    sec.page_width = Cm(21.0); sec.page_height = Cm(29.7)
    sec.top_margin = Cm(1.9); sec.bottom_margin = Cm(1.8)
    sec.left_margin = Cm(2.1); sec.right_margin = Cm(2.1)
    # footer
    footer = sec.footer.paragraphs[0]
    footer.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = footer.add_run('车用红绿灯 / Traffic Band · 项目总结        ')
    set_cn_font(r, size=8.5, color=LIGHT)
    add_page_number(footer)

    i = 0
    first_h2 = False
    in_code = False
    code_lines = []
    table_rows = []
    def flush_table():
        nonlocal table_rows
        if table_rows:
            add_table(doc, table_rows)
            table_rows = []
    while i < len(lines):
        line = lines[i].rstrip()
        if in_code:
            if line.startswith('```'):
                add_code_block(doc, code_lines)
                code_lines = []; in_code = False
            else:
                code_lines.append(line)
            i += 1; continue
        if line.startswith('```'):
            flush_table(); in_code = True; code_lines = []; i += 1; continue
        if line.startswith('|'):
            # gather table
            if not table_rows:
                table_rows = []
            cells = [c.strip() for c in line.strip().strip('|').split('|')]
            if all(re.fullmatch(r':?-{2,}:?', c) for c in cells):
                i += 1; continue
            table_rows.append(cells)
            i += 1; continue
        else:
            flush_table()
        if not line.strip():
            i += 1; continue
        if line.strip() == '---':
            i += 1; continue
        if line.startswith('# '):
            add_heading(doc, line[2:].strip(), 1); first_h2 = False
        elif line.startswith('## '):
            title = line[3:].strip()
            if title.startswith('把一块闲置手环'):
                add_heading(doc, title, 2, first=True); first_h2 = True
            else:
                if title.startswith('一页速览'):
                    doc.add_page_break()
                add_heading(doc, title, 2); first_h2 = False
        elif line.startswith('### '):
            add_heading(doc, line[4:].strip(), 3)
        elif line.startswith('> '):
            add_quote(doc, line[2:].strip())
        elif line.startswith('!['):
            m = re.match(r'!\[([^\]]*)\]\(([^)]+)\)', line)
            if m:
                add_image(doc, ROOT / 'docs' / m.group(2), m.group(1))
        elif re.match(r'^\d+\.\s+', line):
            p = doc.add_paragraph(style='List Number')
            add_inline(p, re.sub(r'^\d+\.\s+', '', line))
        elif line.startswith('- '):
            p = doc.add_paragraph(style='List Bullet')
            add_inline(p, line[2:].strip())
        elif line.startswith('*') and line.endswith('*') and not line.startswith('**'):
            p = doc.add_paragraph(); p.alignment = WD_ALIGN_PARAGRAPH.CENTER
            add_inline(p, line.strip('*'), size=9.0, color=GRAY, base_italic=True)
        else:
            p = doc.add_paragraph()
            add_inline(p, line.strip())
        i += 1
    flush_table()
    if in_code:
        add_code_block(doc, code_lines)
    doc.save(OUT)
    print('saved', OUT, OUT.stat().st_size)

if __name__ == '__main__':
    main()
