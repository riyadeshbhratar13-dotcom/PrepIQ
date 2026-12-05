package com.examiq.admin;

import com.examiq.model.Exam;
import com.examiq.model.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

/** Exams, syllabus versions, PYQs and study material. */
@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminContentController {

    @Autowired
    private Db db;

    @Autowired
    private FileStore files;

    // ---------- Exams ----------

    @GetMapping("/exams")
    public List<Exam> exams() {
        return db.list(Exam.class, "select e from Exam e order by e.category, e.name");
    }

    @PostMapping("/exams")
    public Exam addExam(@RequestBody Map<String, Object> body) {
        return saveExam(new Exam(), body);
    }

    @PutMapping("/exams/{id}")
    public Exam editExam(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return saveExam(db.get(Exam.class, id), body);
    }

    private Exam saveExam(Exam e, Map<String, Object> body) {
        e.setName(Db.text(body, "name"));
        e.setCategory(Db.text(body, "category"));
        e.setVariant(Db.opt(body, "variant"));
        e.setDescription(Db.opt(body, "description"));
        Long chapters = Db.num(body, "chapterCount");
        e.setChapterCount(chapters == null ? 0 : chapters.intValue());
        e.setArchived("true".equals(Db.opt(body, "archived")));
        return db.save(e);
    }

    /** "Remove" archives the exam, so student history linked to it is not lost. */
    @DeleteMapping("/exams/{id}")
    public Exam removeExam(@PathVariable Long id) {
        Exam e = db.get(Exam.class, id);
        e.setArchived(true);
        return db.save(e);
    }

    // ---------- Syllabus versions ----------

    @GetMapping("/exams/{examId}/versions")
    public List<SyllabusVersion> versions(@PathVariable Long examId) {
        return db.list(SyllabusVersion.class,
                "select v from SyllabusVersion v where v.examId = :id order by v.createdAt desc", "id", examId);
    }

    @PostMapping("/exams/{examId}/versions")
    public SyllabusVersion addVersion(@PathVariable Long examId, @RequestBody Map<String, Object> body) {
        db.get(Exam.class, examId);
        SyllabusVersion v = new SyllabusVersion();
        v.examId = examId;
        v.label = Db.text(body, "label");
        v = db.save(v);
        // When the authority revises a syllabus, start the new version as a copy of an old one
        Long copyFrom = Db.num(body, "copyFromVersionId");
        if (copyFrom != null) {
            if (!db.get(SyllabusVersion.class, copyFrom).examId.equals(examId)) {
                throw Db.bad("That version belongs to another exam");
            }
            Map<Long, Long> newIds = new HashMap<>();
            for (SyllabusNode old : nodes(copyFrom)) {      // ordered by id, so parents come first
                SyllabusNode n = new SyllabusNode();
                n.versionId = v.id;
                n.parentId = old.parentId == null ? null : newIds.get(old.parentId);
                n.type = old.type;
                n.name = old.name;
                newIds.put(old.id, db.save(n).id);
            }
        }
        return v;
    }

    @PutMapping("/versions/{id}/current")
    public SyllabusVersion makeCurrent(@PathVariable Long id) {
        SyllabusVersion chosen = db.get(SyllabusVersion.class, id);
        for (SyllabusVersion v : versions(chosen.examId)) {
            v.current = v.id.equals(id);
            db.save(v);
        }
        chosen.current = true;
        return chosen;
    }

    @PostMapping("/versions/{id}/pdf")
    public SyllabusVersion uploadSyllabus(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        SyllabusVersion v = db.get(SyllabusVersion.class, id);
        String old = v.fileName;
        v.fileName = files.savePdf(file);
        v = db.save(v);
        files.remove(old);
        return v;
    }

    @GetMapping("/versions/{id}/pdf")
    public ResponseEntity<Resource> downloadSyllabus(@PathVariable Long id) {
        return files.serve(db.get(SyllabusVersion.class, id).fileName);
    }

    // ---------- Subjects, chapters, topics ----------

    @GetMapping("/versions/{versionId}/nodes")
    public List<SyllabusNode> nodes(@PathVariable Long versionId) {
        return db.list(SyllabusNode.class,
                "select n from SyllabusNode n where n.versionId = :id order by n.id", "id", versionId);
    }

    @PostMapping("/versions/{versionId}/nodes")
    public SyllabusNode addNode(@PathVariable Long versionId, @RequestBody Map<String, Object> body) {
        db.get(SyllabusVersion.class, versionId);
        SyllabusNode n = new SyllabusNode();
        n.versionId = versionId;
        n.type = Db.oneOf(Db.text(body, "type"), "SUBJECT", "CHAPTER", "TOPIC");
        n.name = Db.text(body, "name");
        n.parentId = Db.num(body, "parentId");
        if (n.type.equals("SUBJECT")) {
            n.parentId = null;
        } else {
            SyllabusNode parent = db.get(SyllabusNode.class, n.parentId);
            String expected = n.type.equals("CHAPTER") ? "SUBJECT" : "CHAPTER";
            if (!parent.versionId.equals(versionId) || !parent.type.equals(expected)) {
                throw Db.bad("A " + n.type + " must belong to a " + expected + " in this version");
            }
        }
        return db.save(n);
    }

    @PutMapping("/nodes/{id}")
    public SyllabusNode renameNode(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        SyllabusNode n = db.get(SyllabusNode.class, id);
        n.name = Db.text(body, "name");
        return db.save(n);
    }

    @DeleteMapping("/nodes/{id}")
    public void deleteNode(@PathVariable Long id) {
        for (SyllabusNode child : db.list(SyllabusNode.class,
                "select n from SyllabusNode n where n.parentId = :id", "id", id)) {
            deleteNode(child.id);
        }
        db.delete(SyllabusNode.class, id);
    }

    // ---------- PYQ papers and study material ----------

    @GetMapping("/materials")
    public List<Material> materials() {
        return db.list(Material.class, "select m from Material m order by m.createdAt desc");
    }

    @PostMapping("/materials")
    public Material upload(@RequestParam Map<String, String> form, @RequestParam("file") MultipartFile file,
                           @RequestAttribute("staff") User staff) {
        Material m = new Material();
        fill(m, new HashMap<>(form));
        m.status = "DRAFT";
        m.uploadedBy = staff.getEmail();
        m.fileName = files.savePdf(file);
        return db.save(m);
    }

    /** Any edit sends the material back to DRAFT so it is verified again. */
    @PutMapping("/materials/{id}")
    public Material edit(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Material m = db.get(Material.class, id);
        fill(m, body);
        m.status = "DRAFT";
        m.verifiedBy = null;
        return db.save(m);
    }

    private void fill(Material m, Map<String, Object> body) {
        m.examId = Db.num(body, "examId");
        db.get(Exam.class, m.examId);
        m.title = Db.text(body, "title");
        m.category = Db.oneOf(Db.text(body, "category"), "PYQ", "STUDY_MATERIAL");
        m.subject = Db.text(body, "subject");
        m.paperType = Db.opt(body, "paperType");
        Long year = Db.num(body, "examYear");
        m.examYear = year == null ? null : year.intValue();
        if (m.category.equals("PYQ") && (m.examYear == null || m.paperType == null)) {
            throw Db.bad("A PYQ needs a year and a paper type");
        }
    }

    @PutMapping("/materials/{id}/status")
    public Material review(@PathVariable Long id, @RequestBody Map<String, Object> body,
                           @RequestAttribute("staff") User staff) {
        Material m = db.get(Material.class, id);
        String next = Db.oneOf(Db.text(body, "status"), "DRAFT", "VERIFIED", "PUBLISHED", "REJECTED");
        if (next.equals("PUBLISHED") && !"VERIFIED".equals(m.status)) throw Db.bad("Verify the material before publishing");
        if (next.equals("VERIFIED")) m.verifiedBy = staff.getEmail();
        m.status = next;
        return db.save(m);
    }

    @GetMapping("/materials/{id}/file")
    public ResponseEntity<Resource> download(@PathVariable Long id) {
        return files.serve(db.get(Material.class, id).fileName);
    }

    @DeleteMapping("/materials/{id}")
    public void delete(@PathVariable Long id) {
        String name = db.get(Material.class, id).fileName;
        db.delete(Material.class, id);
        files.remove(name);
    }
}
