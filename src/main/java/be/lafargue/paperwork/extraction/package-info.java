/**
 * Port extracting a document's text: PDF text layer (PDFBox) then Tesseract OCR as a fallback,
 * run through a bounded background queue (architecture.md 5, 6.2).
 */
package be.lafargue.paperwork.extraction;
