/*
 * Shared PrepIQ/ExamIQ Runtime Endpoint Configuration
 * - In local development (separate ports), defaults to localhost:8080 (Java) and localhost:5000 (Python AI).
 * - Inside Docker Compose, Nginx overwrites this file at container startup with "" so /api and /api/ai
 *   route through the same-origin Nginx reverse proxy with zero CORS or hostname issues.
 */
(function () {
  var existing = window.EXAMIQ_CONFIG || {};
  var host = (window.location && window.location.hostname) ? window.location.hostname : "localhost";
  window.EXAMIQ_CONFIG = {
    API_BASE: typeof existing.API_BASE === "string" ? existing.API_BASE : ("http://" + host + ":8080"),
    AI_BASE: typeof existing.AI_BASE === "string" ? existing.AI_BASE : ("http://" + host + ":5000")
  };
  window.examiqApiUrl = function (path) {
    var base = window.EXAMIQ_CONFIG.API_BASE;
    return base + (path.charAt(0) === "/" ? path : "/" + path);
  };
  window.examiqAiUrl = function (path) {
    var base = window.EXAMIQ_CONFIG.AI_BASE;
    return base + (path.charAt(0) === "/" ? path : "/" + path);
  };
})();
