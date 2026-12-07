package com.examiq;

import com.examiq.model.User;
import com.examiq.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootApplication
public class ExamIQApplication {
    public static void main(String[] args) {
        SpringApplication.run(ExamIQApplication.class, args);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CommandLineRunner seedDefaultAdmin(
            UserRepository userRepository,
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            @Value("${examiq.admin.email:admin@prepiq.com}") String adminEmail,
            @Value("${examiq.admin.password:Admin@123}") String adminPassword,
            @Value("${examiq.admin.name:PrepIQ Admin}") String adminName) {
        return args -> {
            String normalizedEmail = adminEmail.trim().toLowerCase();
            if (userRepository.findByEmail(normalizedEmail).isEmpty()) {
                User admin = new User();
                admin.setFullName(adminName);
                admin.setEmail(normalizedEmail);
                admin.setPassword(passwordEncoder.encode(adminPassword));
                admin.setRole("ADMIN");
                userRepository.save(admin);
            }

            Object[][] seedExams = {
                {1L, "JEE Mains", "Joint Entrance Examination (Mains)", "engineering", 25},
                {2L, "NEET", "National Eligibility cum Entrance Test", "medical", 22},
                {3L, "SSC CGL", "Staff Selection Commission Combined Graduate Level", "government", 18},
                {4L, "UPSC CSE", "Union Public Service Commission Civil Services", "government", 30},
                {5L, "MPSC", "Maharashtra Public Service Commission", "government", 24},
                {6L, "SSC CHSL", "Staff Selection Commission Combined Higher Secondary", "government", 18},
                {7L, "Banking Exams", "IBPS PO/Clerk and SBI Banking Examinations", "government", 20},
                {8L, "Railway Exams", "RRB NTPC and Group D Examinations", "government", 20},
                {9L, "NDA", "National Defence Academy Written Examination", "government", 22},
                {10L, "CDS", "Combined Defence Services Examination", "government", 20},
                {11L, "JEE Advanced", "Joint Entrance Examination (Advanced)", "engineering", 28},
                {12L, "MHT CET", "Maharashtra Common Entrance Test (PCM / PCB)", "engineering", 24},
                {13L, "CUET", "Common University Entrance Test", "general", 20},
                {14L, "GATE", "Graduate Aptitude Test in Engineering", "engineering", 25},
                {15L, "CAT", "Common Admission Test (MBA)", "management", 18}
            };
            for (Object[] row : seedExams) {
                Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM exams WHERE id = ?", Integer.class, row[0]);
                if (exists != null && exists == 0) {
                    jdbc.update("INSERT INTO exams (id, name, description, category, chapter_count) VALUES (?, ?, ?, ?, ?)",
                            row[0], row[1], row[2], row[3], row[4]);
                }
            }

            syncPostgresExamSequence(jdbc);
        };
    }

    private void syncPostgresExamSequence(JdbcTemplate jdbc) {
        String dbProduct = jdbc.execute((ConnectionCallback<String>) conn ->
                conn.getMetaData().getDatabaseProductName());
        if (dbProduct != null && dbProduct.toLowerCase().contains("postgresql")) {
            jdbc.queryForObject(
                    "SELECT setval(pg_get_serial_sequence('exams', 'id'), COALESCE((SELECT MAX(id) FROM exams), 1), true)",
                    Long.class);
        }
    }
}