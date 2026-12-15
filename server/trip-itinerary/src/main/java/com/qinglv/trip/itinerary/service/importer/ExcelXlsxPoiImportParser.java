package com.qinglv.trip.itinerary.service.importer;

import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.itinerary.dto.PoiImportRow;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Zero-dependency OOXML (.xlsx) parser and template generator using JDK standard Zip + XML APIs.
 */
@Component
public class ExcelXlsxPoiImportParser implements PoiImportParser {

    @Override
    public String format() {
        return "EXCEL";
    }

    @Override
    public List<PoiImportRow> parse(byte[] bytes) {
        try {
            byte[] sharedStringsXml = null;
            byte[] sheetXml = null;

            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName();
                    if ("xl/sharedStrings.xml".equals(name)) {
                        sharedStringsXml = zis.readAllBytes();
                    } else if (sheetXml == null && name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                        sheetXml = zis.readAllBytes();
                    }
                }
            }

            if (sheetXml == null) {
                throw new BizException(ErrorCode.BAD_REQUEST, "无效的 Excel (.xlsx) 文件：未找到工作表");
            }

            List<String> sharedStrings = sharedStringsXml != null ? parseSharedStrings(sharedStringsXml) : List.of();
            List<List<String>> table = parseSheet(sheetXml, sharedStrings);
            if (table.size() < 2) {
                return List.of();
            }

            Map<String, Integer> headers = TabularPoiRowMapper.indexHeaders(table.get(0));
            List<PoiImportRow> rows = new ArrayList<>();
            for (int i = 1; i < table.size(); i++) {
                List<String> cells = table.get(i);
                if (cells.stream().allMatch(c -> c == null || c.trim().isEmpty())) {
                    continue;
                }
                rows.add(TabularPoiRowMapper.mapRow(i + 1, cells, headers));
            }
            return rows;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Excel (.xlsx) 解析失败: " + ex.getMessage());
        }
    }

    public byte[] generateTemplateXlsx() {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos)) {
            writeZipEntry(zos, "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                            + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                            + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                            + "</Types>");
            writeZipEntry(zos, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                            + "</Relationships>");
            writeZipEntry(zos, "xl/workbook.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                            + "<sheets><sheet name=\"POIs\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            writeZipEntry(zos, "xl/_rels/workbook.xml.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                            + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                            + "</Relationships>");

            List<String> sample = List.of(
                    "西安", "陕西历史博物馆", "AMAP_XIAN_SXLS", "CULTURE", "MORNING",
                    "85", "GRADE_5A,INDOOR,NEED_RESERVE", "", "周一", "",
                    "免费需预约", "09:00-17:30", "150", "34.2241", "108.9547",
                    "馆藏丰富的国家级综合历史博物馆", "true"
            );
            StringBuilder sheet = new StringBuilder();
            sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                    .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            appendXmlRow(sheet, 1, TabularPoiRowMapper.TEMPLATE_HEADERS);
            appendXmlRow(sheet, 2, sample);
            sheet.append("</sheetData></worksheet>");
            writeZipEntry(zos, "xl/worksheets/sheet1.xml", sheet.toString());
            zos.finish();
            return baos.toByteArray();
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成 Excel 模板失败: " + ex.getMessage());
        }
    }

    private void appendXmlRow(StringBuilder sb, int rowNum, List<String> cols) {
        sb.append("<row r=\"").append(rowNum).append("\">");
        for (int i = 0; i < cols.size(); i++) {
            String ref = colIndexToLetters(i) + rowNum;
            sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t>")
                    .append(escapeXml(cols.get(i)))
                    .append("</t></is></c>");
        }
        sb.append("</row>");
    }

    private void writeZipEntry(ZipOutputStream zos, String name, String content) throws Exception {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private List<String> parseSharedStrings(byte[] xml) throws Exception {
        Document doc = safeDocumentBuilder().parse(new ByteArrayInputStream(xml));
        NodeList sis = doc.getElementsByTagName("si");
        List<String> result = new ArrayList<>();
        for (int i = 0; i < sis.getLength(); i++) {
            Element si = (Element) sis.item(i);
            NodeList ts = si.getElementsByTagName("t");
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < ts.getLength(); j++) {
                sb.append(ts.item(j).getTextContent());
            }
            result.add(sb.toString());
        }
        return result;
    }

    private List<List<String>> parseSheet(byte[] xml, List<String> sharedStrings) throws Exception {
        Document doc = safeDocumentBuilder().parse(new ByteArrayInputStream(xml));
        NodeList rows = doc.getElementsByTagName("row");
        List<List<String>> table = new ArrayList<>();
        for (int i = 0; i < rows.getLength(); i++) {
            Element rowEl = (Element) rows.item(i);
            NodeList cells = rowEl.getElementsByTagName("c");
            List<String> rowVals = new ArrayList<>();
            for (int j = 0; j < cells.getLength(); j++) {
                Element cellEl = (Element) cells.item(j);
                int colIdx = cellRefToColIndex(cellEl.getAttribute("r"), rowVals.size());
                while (rowVals.size() < colIdx) {
                    rowVals.add("");
                }
                rowVals.add(extractCellValue(cellEl, sharedStrings));
            }
            table.add(rowVals);
        }
        return table;
    }

    private String extractCellValue(Element cellEl, List<String> sharedStrings) {
        String type = cellEl.getAttribute("t");
        if ("inlineStr".equals(type)) {
            NodeList ts = cellEl.getElementsByTagName("t");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < ts.getLength(); i++) {
                sb.append(ts.item(i).getTextContent());
            }
            return sb.toString();
        }
        NodeList vs = cellEl.getElementsByTagName("v");
        if (vs.getLength() == 0) {
            return "";
        }
        String raw = vs.item(0).getTextContent();
        if ("s".equals(type)) {
            try {
                int idx = Integer.parseInt(raw.trim());
                return idx >= 0 && idx < sharedStrings.size() ? sharedStrings.get(idx) : "";
            } catch (Exception ignored) {
                return "";
            }
        }
        return raw;
    }

    private int cellRefToColIndex(String ref, int fallback) {
        if (ref == null || ref.isBlank()) return fallback;
        int col = 0;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                col = col * 26 + (c - 'A' + 1);
            } else if (c >= 'a' && c <= 'z') {
                col = col * 26 + (c - 'a' + 1);
            } else {
                break;
            }
        }
        return col > 0 ? col - 1 : fallback;
    }

    private String colIndexToLetters(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n >= 0) {
            sb.insert(0, (char) ('A' + (n % 26)));
            n = n / 26 - 1;
        }
        return sb.toString();
    }

    private String escapeXml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private DocumentBuilder safeDocumentBuilder() throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return dbf.newDocumentBuilder();
    }
}
