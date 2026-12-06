package com.examiq.student;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/** Built-in subjects and chapters for every exam, loaded once from syllabus/catalog.json. */
@Component
public class SyllabusCatalog {
    private final Map<String, Map<String, List<SyllabusLogic.SubjectDef>>> data;

    public SyllabusCatalog() {
        try (InputStream in = SyllabusCatalog.class.getResourceAsStream("/syllabus/catalog.json")) {
            if (in == null) throw new IllegalStateException("syllabus/catalog.json is missing");
            data = new ObjectMapper().readValue(in, new TypeReference<>() {});
        } catch (IOException e) {
            throw new IllegalStateException("Could not read syllabus/catalog.json", e);
        }
    }

    /** variant is "" for exams without variants. */
    public List<SyllabusLogic.SubjectDef> subjects(String exam, String variant) {
        Map<String, List<SyllabusLogic.SubjectDef>> byVariant = data.get(exam);
        List<SyllabusLogic.SubjectDef> list = byVariant == null ? null : byVariant.get(variant);
        if (list == null) throw new BadInput("No syllabus is available for " + exam + (variant.isEmpty() ? "" : " " + variant));
        return list;
    }
}
