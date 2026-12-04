package com.examiq.admin;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/** Small query helpers so the admin module does not need one repository per table. */
@Component
@Transactional
public class Db {
    @PersistenceContext
    private EntityManager em;

    public <T> T get(Class<T> type, Long id) {
        T found = id == null ? null : em.find(type, id);
        if (found == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, type.getSimpleName() + " not found");
        return found;
    }

    public <T> T save(T entity) {
        T merged = em.merge(entity);
        em.flush();
        return merged;
    }

    public <T> void delete(Class<T> type, Long id) {
        em.remove(get(type, id));
    }

    /** params are name/value pairs: list(User.class, "from User u where u.role = :r", "r", "STUDENT") */
    public <T> List<T> list(Class<T> type, String jpql, Object... params) {
        TypedQuery<T> query = em.createQuery(jpql, type);
        for (int i = 0; i < params.length; i += 2) query.setParameter((String) params[i], params[i + 1]);
        return query.getResultList();
    }

    public long count(String jpql, Object... params) {
        return list(Long.class, jpql, params).get(0);
    }

    public static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public static String text(Map<String, Object> body, String key) {
        Object v = body.get(key);
        if (v == null || v.toString().isBlank()) throw bad(key + " is required");
        return v.toString().trim();
    }

    public static String opt(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null || v.toString().isBlank() ? null : v.toString().trim();
    }

    public static Long num(Map<String, Object> body, String key) {
        String v = opt(body, key);
        try {
            return v == null ? null : Long.valueOf(v);
        } catch (NumberFormatException e) {
            throw bad(key + " must be a number");
        }
    }

    public static String oneOf(String value, String... allowed) {
        for (String a : allowed) if (a.equals(value)) return a;
        throw bad("Value must be one of: " + String.join(", ", allowed));
    }
}
