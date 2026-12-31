package com.mtcrm.common.api;

import com.mtcrm.common.exception.BadRequestException;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Minimal RFC 4180 CSV reader for bounded, tenant-scoped imports. */
public final class CsvImport {
    public static final int MAX_ROWS = 1000;
    public static final long MAX_BYTES = 2L * 1024 * 1024;

    private CsvImport() {}

    public record Row(int line, Map<String, String> values) {
        public String get(String... names) {
            for (String name : names) {
                String value = values.get(normalize(name));
                if (value != null && !value.isBlank()) return value.trim();
            }
            return null;
        }
    }

    public record Result(int imported, int skipped, List<String> errors) {}

    public static List<Row> read(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BadRequestException("CSV file is required");
        if (file.getSize() > MAX_BYTES) throw new BadRequestException("CSV file must be 2 MB or smaller");
        String text;
        try {
            text = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new BadRequestException("Could not read CSV file");
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        List<List<String>> records = parse(text);
        if (records.isEmpty()) throw new BadRequestException("CSV file is empty");
        List<String> headers = records.get(0).stream().map(CsvImport::normalize).toList();
        if (headers.stream().allMatch(String::isBlank)) throw new BadRequestException("CSV header row is required");
        List<Row> rows = new ArrayList<>();
        for (int i = 1; i < records.size(); i++) {
            List<String> record = records.get(i);
            if (record.stream().allMatch(v -> v == null || v.isBlank())) continue;
            if (rows.size() >= MAX_ROWS) throw new BadRequestException("CSV import is limited to " + MAX_ROWS + " rows");
            Map<String, String> values = new LinkedHashMap<>();
            for (int c = 0; c < headers.size(); c++)
                values.put(headers.get(c), c < record.size() ? record.get(c) : "");
            rows.add(new Row(i + 1, values));
        }
        if (rows.isEmpty()) throw new BadRequestException("CSV file has no data rows");
        return rows;
    }

    static List<List<String>> parse(String text) {
        List<List<String>> records = new ArrayList<>();
        List<String> record = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { field.append('"'); i++; }
                    else quoted = false;
                } else field.append(ch);
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                record.add(field.toString()); field.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                record.add(field.toString()); field.setLength(0);
                records.add(record); record = new ArrayList<>();
            } else field.append(ch);
        }
        if (quoted) throw new BadRequestException("CSV file has an unterminated quoted field");
        if (field.length() > 0 || !record.isEmpty()) { record.add(field.toString()); records.add(record); }
        return records;
    }

    private static String normalize(String header) {
        return header == null ? "" : header.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
