from docx import Document
from docx.oxml import parse_xml
from docx.oxml.ns import nsdecls, qn
import os
import shutil

def copy_paragraph(para, target_doc):
    """Copy a paragraph with all its formatting to target document"""
    new_para = target_doc.add_paragraph()
    
    # Copy paragraph style
    if para.style:
        new_para.style = para.style
    
    # Copy paragraph formatting (alignment, etc.)
    if para.alignment:
        new_para.alignment = para.alignment
    
    # Copy all runs with formatting
    for run in para.runs:
        new_run = new_para.add_run(run.text)
        new_run.bold = run.bold
        new_run.italic = run.italic
        new_run.underline = run.underline
        if run.font.size:
            new_run.font.size = run.font.size
        if run.font.color.rgb:
            new_run.font.color.rgb = run.font.color.rgb
        if run.font.name:
            new_run.font.name = run.font.name
    
    # If paragraph has no runs but has text, add it
    if not para.runs and para.text:
        new_para.text = para.text

def copy_table(table, target_doc):
    """Copy a table with all its content and formatting to target document"""
    new_table = target_doc.add_table(rows=len(table.rows), cols=len(table.columns))
    if table.style:
        new_table.style = table.style
    
    # Copy table content
    for i, row in enumerate(table.rows):
        for j, cell in enumerate(row.cells):
            # Clear default paragraph
            new_table.rows[i].cells[j].paragraphs[0].clear()
            
            # Copy all paragraphs from cell
            for para in cell.paragraphs:
                copy_paragraph(para, new_table.rows[i].cells[j])

# Define paths
base_path = "Updated doc"
deliverable_1_path = os.path.join(base_path, "ITMDA3-34-Project Deliverable 1-Pretoria-Low-key Legends[1].docx")
deliverable_2_path = os.path.join(base_path, "Deliverable 2.docx")
deliverable_3_path = os.path.join(base_path, "Deliverable 3.docx")
deliverable_4_path = os.path.join(base_path, "Deliverable 4.docx")
deliverable_5_path = os.path.join(base_path, "Deliverable-5 UPDATED.docx")
deliverable_6_path = os.path.join(base_path, "Deliverable_6 UPDATE .docx")

# Read Deliverable 1 (base document)
print("Reading Deliverable 1...")
doc1 = Document(deliverable_1_path)

# Read and append content from Deliverables 2-6
deliverables = [
    ("Deliverable 2", deliverable_2_path),
    ("Deliverable 3", deliverable_3_path),
    ("Deliverable 4", deliverable_4_path),
    ("Deliverable 5", deliverable_5_path),
    ("Deliverable 6", deliverable_6_path)
]

for name, path in deliverables:
    print(f"Reading {name}...")
    try:
        doc = Document(path)
        
        # Add all paragraphs from the deliverable
        for paragraph in doc.paragraphs:
            copy_paragraph(paragraph, doc1)
        
        # Add tables from the deliverable
        for table in doc.tables:
            copy_table(table, doc1)
        
        print(f"  Added {len(doc.paragraphs)} paragraphs and {len(doc.tables)} tables from {name}")
    except Exception as e:
        print(f"  Error processing {name}: {e}")

# Save the combined document (update Deliverable 1 as requested)
# First save to a temporary file, then try to replace the original
temp_path = deliverable_1_path + ".temp"
print(f"\nSaving combined document...")
doc1.save(temp_path)

# Try to replace the original file
try:
    if os.path.exists(deliverable_1_path):
        os.remove(deliverable_1_path)
    shutil.move(temp_path, deliverable_1_path)
    print(f"Deliverable 1 has been updated with content from Deliverables 2-6.")
except PermissionError:
    print(f"Warning: Could not overwrite Deliverable 1 (file may be open).")
    print(f"Combined document saved as: {temp_path}")
    print(f"Please close Deliverable 1 and rename {temp_path} to replace it.")
except Exception as e:
    print(f"Error saving: {e}")
    if os.path.exists(temp_path):
        print(f"Combined document saved as: {temp_path}")

