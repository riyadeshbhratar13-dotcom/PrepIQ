package com.examiq;

import com.examiq.model.User;
import com.examiq.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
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
        };
    }
}