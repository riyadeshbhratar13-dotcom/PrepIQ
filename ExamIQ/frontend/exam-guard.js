/*
 * Exam lock for the student portal.
 * A student can use only the exam they enrolled in plus exams an admin unlocked for them.
 * The backend enforces this (403 EXAM_LOCKED); this script just makes the dropdowns show it.
 *
 * Usage, before the page's own script:  <script src="exam-guard.js"></script>
 *                                       <script>ExamGuard.attach("examSelect");</script>
 */
(function () {
  const API = "http://localhost:8080/api";
  const ALIASES = { "JEE Main": "JEE Mains", "NEET UG": "NEET", "UPSC Prelims": "UPSC CSE" };
  const canon = n => ALIASES[n] || n;
  const token = () => localStorage.getItem("examiq_token") || "";

  const state = { loaded: false, enrolled: null, allowed: [] };

  const ready = fetch(API + "/me/access", { headers: { "X-Auth-Token": token() } })
    .then(r => (r.ok ? r.json() : null))
    .then(d => {
      if (!d) return;
      state.loaded = true;
      state.enrolled = d.enrolledExam || null;
      state.allowed = (d.allowed || []).map(canon);
      localStorage.setItem("allowedExams", JSON.stringify(state.allowed));
    })
    .catch(() => {});   // backend down: leave dropdowns alone, the backend still enforces

  const isAllowed = v => !v || !state.loaded || (state.enrolled === null ? true : state.allowed.includes(canon(v)));

  function lockOptions(sel) {
    if (!state.loaded || state.enrolled === null) return;
    sel._guardBusy = true;
    [...sel.options].forEach(o => {
      if (!o.value) return;
      const ok = isAllowed(o.value);
      o.disabled = !ok;
      const plain = o.textContent.replace(/^🔒\s*/, "");
      o.textContent = ok ? plain : "🔒 " + plain;
    });
    sel._guardBusy = false;
  }

  function attach(id) {
    const sel = document.getElementById(id);
    if (!sel) return;
    let prev = sel.value;

    // Runs before the page's own change listeners because it is registered first.
    sel.addEventListener("change", async function (e) {
      const v = sel.value;
      if (!v) return;
      await ready;
      if (state.loaded && state.enrolled === null) {
        const ok = confirm('Enroll in "' + v + '"?\n\nYou can use only this exam for free and cannot change it later. Other exams are locked until they are unlocked for you.');
        if (!ok) { e.stopImmediatePropagation(); sel.value = prev; return; }
        const r = await fetch(API + "/me/exam", {
          method: "PUT",
          headers: { "Content-Type": "application/json", "X-Auth-Token": token() },
          body: JSON.stringify({ examName: v })
        }).catch(() => null);
        if (r && r.ok) {
          const d = await r.json();
          state.enrolled = d.enrolledExam; state.allowed = (d.allowed || []).map(canon);
          lockOptions(sel);
        } else if (r && r.status === 403) {
          e.stopImmediatePropagation();
          alert('"' + v + '" is locked for your account.');
          sel.value = prev;
          return;
        }
      } else if (!isAllowed(v)) {
        e.stopImmediatePropagation();
        alert('"' + v + '" is locked. You are enrolled in ' + state.enrolled + '. Contact support to unlock more exams.');
        sel.value = prev;
        return;
      }
      prev = v;
    });

    // Some pages fill the dropdown after load; relock whenever options change.
    new MutationObserver(() => { if (!sel._guardBusy) lockOptions(sel); }).observe(sel, { childList: true });

    ready.then(() => {
      lockOptions(sel);
      if (state.loaded && state.enrolled === null) {
        if (sel.querySelector('option[value=""]')) {
          sel.value = "";
        }
      } else if (state.loaded && state.enrolled && sel.value && !isAllowed(sel.value)) {
        const target = [...sel.options].find(o => canon(o.value) === state.enrolled);
        if (target) { sel.value = target.value; sel.dispatchEvent(new Event("change")); }
      }
      prev = sel.value;
    });
  }

  window.ExamGuard = { attach, ready, isAllowed, state };
})();
