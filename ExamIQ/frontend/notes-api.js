/*
 * PixieIQ Notes & Flashcards Backend API Client
 * Implements the window.PIXIEIQ_API contract against the Java Spring Boot backend (localhost:8080).
 * Keeps AI credentials strictly on the server side; authenticates requests via student X-Auth-Token.
 */
(function () {
  const cfg = window.EXAMIQ_CONFIG || {};
  const API_BASE = (typeof cfg.API_BASE === "string" ? cfg.API_BASE : "http://localhost:8080") + "/api";

  function getToken() {
    return localStorage.getItem("examiq_token") || "";
  }

  function authHeaders(extra) {
    const headers = Object.assign({}, extra || {});
    const token = getToken();
    if (token) {
      headers["X-Auth-Token"] = token;
    }
    return headers;
  }

  function makeCodedError(status, data, fallback) {
    const err = new Error((data && data.message) || fallback || ("Request failed (" + status + ")"));
    err.status = status;
    err.code = (data && data.code) || "";
    err.data = data || null;
    return err;
  }

  async function parseJsonSafe(res) {
    const text = await res.text();
    if (!text) return {};
    try {
      return JSON.parse(text);
    } catch (_) {
      return { message: text };
    }
  }

  async function apiFetch(path, options) {
    const opts = Object.assign({ method: "GET" }, options || {});
    opts.headers = authHeaders(opts.headers);
    const res = await fetch(API_BASE + path, opts);
    const data = await parseJsonSafe(res);
    if (!res.ok) {
      throw makeCodedError(res.status, data);
    }
    return data;
  }

  async function getUploadQuota() {
    if (!getToken()) {
      throw makeCodedError(401, { code: "AUTH_REQUIRED", message: "Please log in to view your upload quota." });
    }
    return apiFetch("/notes/quota");
  }

  async function listNotes() {
    if (!getToken()) return [];
    return apiFetch("/notes/history");
  }

  async function getNote(noteOrDeckId) {
    return apiFetch("/notes/" + encodeURIComponent(noteOrDeckId));
  }

  async function getNoteStatus(noteId) {
    return apiFetch("/notes/" + encodeURIComponent(noteId) + "/status");
  }

  async function deleteNote(noteId) {
    return apiFetch("/notes/" + encodeURIComponent(noteId), { method: "DELETE" });
  }

  async function getProgress(deckOrNoteId) {
    return apiFetch("/flashcards/" + encodeURIComponent(deckOrNoteId) + "/progress");
  }

  async function saveProgress(deckOrNoteId, payload) {
    return apiFetch("/flashcards/" + encodeURIComponent(deckOrNoteId) + "/progress", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload || {})
    });
  }

  async function askPixie(question, options) {
    if (!getToken()) {
      throw makeCodedError(401, { code: "AUTH_REQUIRED", message: "Please log in to ask Pixie about your notes." });
    }
    const opts = options || {};
    return apiFetch("/notes/ask-pixie", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        question,
        documentId: opts.documentId || null,
        deckId: opts.deckId || null,
        currentCard: opts.currentCard || null
      })
    });
  }

  async function downloadOriginalFile(noteId, fileName) {
    const res = await fetch(API_BASE + "/notes/" + encodeURIComponent(noteId) + "/file", {
      headers: authHeaders()
    });
    if (!res.ok) {
      const data = await parseJsonSafe(res);
      throw makeCodedError(res.status, data, "Could not download the original notes file.");
    }
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = fileName || ("notes-" + noteId);
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1500);
  }

  async function analyzeNotes(file, metadata, onProgress) {
    if (!getToken()) {
      throw makeCodedError(401, { code: "AUTH_REQUIRED", message: "Please log in first to upload and analyze notes." });
    }
    const form = new FormData();
    form.append("file", file);
    if (metadata && metadata.subject) form.append("subject", metadata.subject);
    if (metadata && metadata.exam) form.append("exam", metadata.exam);
    // Process larger documents (> 512 KB) asynchronously so status polling tracks progress cleanly
    if (file && file.size > 512 * 1024) {
      form.append("async", "true");
    }

    const res = await fetch(API_BASE + "/notes/analyze", {
      method: "POST",
      headers: authHeaders(),
      body: form
    });
    const data = await parseJsonSafe(res);

    if (!res.ok) {
      if (data && (data.code === "FREE_UPLOAD_LIMIT_REACHED" || data.code === "EMPTY_FILE")) {
        return data;
      }
      throw makeCodedError(res.status, data, "Upload analysis failed.");
    }

    if (!data.async && data.processingStatus !== "PROCESSING") {
      return data;
    }

    const docId = data.documentId || (data.note && data.note.id);
    if (!docId) {
      throw makeCodedError(500, { code: "PROCESSING_FAILED", message: "Server did not return a document ID for status tracking." });
    }

    const maxWaitMs = 4 * 60 * 1000;
    const started = Date.now();
    while (Date.now() - started < maxWaitMs) {
      await new Promise(r => setTimeout(r, 1200));
      const statusData = await getNoteStatus(docId);
      if (typeof onProgress === "function") {
        onProgress(statusData.progressPercent || 50, statusData.statusMessage || "Analyzing document...");
      }
      if (statusData.processingStatus === "COMPLETED") {
        return statusData;
      }
      if (statusData.processingStatus === "FAILED") {
        if (statusData.errorCode === "EMPTY_FILE") {
          return { code: "EMPTY_FILE", message: statusData.statusMessage };
        }
        throw makeCodedError(422, { code: statusData.errorCode || "PROCESSING_FAILED", message: statusData.statusMessage || "Processing failed." });
      }
    }
    throw makeCodedError(504, { code: "PROCESSING_TIMEOUT", message: "Document processing is still running in the background. Check My History shortly." });
  }

  async function sendFeedback(state, actionId, feedbackType) {
    const aiUrl = typeof window.examiqAiUrl === "function"
      ? window.examiqAiUrl("/api/ai/pixie-feedback")
      : ((typeof cfg.AI_BASE === "string" ? cfg.AI_BASE : "http://localhost:5000") + "/api/ai/pixie-feedback");
    const res = await fetch(aiUrl, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        state: state || "general_doubt",
        actionId: Number.isFinite(Number(actionId)) ? Number(actionId) : 0,
        feedbackType: feedbackType || "thumbs_up"
      })
    });
    const data = await parseJsonSafe(res);
    if (!res.ok) {
      throw makeCodedError(res.status, data, "Could not record Pixie feedback.");
    }
    return data;
  }

  function openSubscription() {
    const statusBox = document.getElementById("uploadStatus");
    if (statusBox) {
      statusBox.className = "status show info";
      statusBox.textContent = "PixieIQ Premium (unlimited Monthly & Yearly notes uploads) is coming soon! Payment integration is deferred until final release.";
      statusBox.scrollIntoView({ behavior: "smooth", block: "nearest" });
    } else {
      alert("PixieIQ Premium (unlimited Monthly & Yearly notes uploads) is coming soon!");
    }
  }

  window.PIXIEIQ_API = {
    getUploadQuota,
    analyzeNotes,
    listNotes,
    getNote,
    getNoteStatus,
    deleteNote,
    getProgress,
    saveProgress,
    askPixie,
    sendFeedback,
    downloadOriginalFile,
    openSubscription
  };
})();
