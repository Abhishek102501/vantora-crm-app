package com.mtcrm.common.api;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class CsvImportTest {
    @Test
    void parsesQuotedFieldsAndNormalizesHeaders() {
        String csv = "First Name,Last Name,Company,Notes\nAarav,Shah,\"Orbit, Labs\",\"said \"\"hello\"\"\"\n";
        var file = new MockMultipartFile("file", "leads.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        var rows = CsvImport.read(file);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("firstName")).isEqualTo("Aarav");
        assertThat(rows.get(0).get("company")).isEqualTo("Orbit, Labs");
        assertThat(rows.get(0).get("notes")).isEqualTo("said \"hello\"");
    }
}
