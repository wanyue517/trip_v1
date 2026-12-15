package com.qinglv.trip.itinerary.service.importer;

import com.qinglv.trip.itinerary.dto.PoiImportRow;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class CsvPoiImportParser implements PoiImportParser {

    @Override
    public String format() {
        return "CSV";
    }

    @Override
    public List<PoiImportRow> parse(byte[] bytes) {
        String raw = new String(bytes, StandardCharsets.UTF_8);
        if (raw.startsWith("\uFEFF")) {
            raw = raw.substring(1);
        }
        List<List<String>> table = parseCsv(raw);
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
    }

    private List<List<String>> parseCsv(String text) {
        List<List<String>> result = new ArrayList<>();
        List<String> currentRow = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    currentRow.add(cell.toString());
                    cell.setLength(0);
                } else if (ch == '\r') {
                    // ignore CR
                } else if (ch == '\n') {
                    currentRow.add(cell.toString());
                    cell.setLength(0);
                    result.add(currentRow);
                    currentRow = new ArrayList<>();
                } else {
                    cell.append(ch);
                }
            }
        }
        if (cell.length() > 0 || !currentRow.isEmpty()) {
            currentRow.add(cell.toString());
            result.add(currentRow);
        }
        return result;
    }
}
