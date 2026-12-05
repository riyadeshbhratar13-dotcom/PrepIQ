/*
 * Exam lock for the student portal.
 * A student can use only the exam they enrolled in plus exams an admin unlocked for them.
 * The backend enforces this (403 EXAM_LOCKED); this script just makes the dropdowns show it.
 *
 * Usage, before the page's own script:  <script src="exam-guard.js"></script>
 *                                       <script>ExamGuard.attach("examSelect");</script>
 */
(function () {
  const cfg = window.EXAMIQ_CONFIG || {};
  const API = (typeof cfg.API_BASE === "string" ? cfg.API_BASE : "http://localhost:8080") + "/api";
  const ALIASES = { "JEE Main": "JEE Mains", "NEET UG": "NEET", "UPSC Prelims": "UPSC CSE" };
  const canon = n => ALIASES[n] || n;
  const token = () => localStorage.getItem("examiq_token") || "";

  const state = { lockEnabled: false, loaded: false, enrolled: null, allowed: [], price: 499 };

  const ready = fetch(API + "/me/access", { headers: { "X-Auth-Token": token() } })
    .then(r => (r.ok ? r.json() : null))
    .then(d => {
      if (!d) return;
      state.loaded = true;
      state.lockEnabled = Boolean(d.lockEnabled);
      state.enrolled = d.enrolledExam || null;
      state.allowed = (d.allowed || []).map(canon);
      if (d.price) state.price = d.price;
      localStorage.setItem("allowedExams", JSON.stringify(state.allowed));
    })
    .catch(() => {});   // backend down: leave dropdowns alone, the backend still enforces

  const isAllowed = v => !v || !state.loaded || !state.lockEnabled || (state.enrolled === null ? true : state.allowed.includes(canon(v)));

  function lockOptions(sel) {
    if (!state.loaded) return;
    const enforce = state.lockEnabled && state.enrolled !== null;
    sel._guardBusy = true;
    [...sel.options].forEach(o => {
      if (!o.value) return;
      const ok = !enforce || isAllowed(o.value);
      o.disabled = false;
      const plain = o.textContent.replace(/^🔒\s*/, "");
      o.textContent = ok ? plain : "🔒 " + plain;
    });
    sel._guardBusy = false;
  }


  function showUnlockModal(exam, sel) {
    const name = canon(exam);
    if (!document.getElementById("egStyle")) {
      const st = document.createElement("style");
      st.id = "egStyle";
      st.textContent =
        ".eg-bg{position:fixed;inset:0;background:rgba(15,23,42,.55);display:flex;align-items:center;justify-content:center;z-index:99999;padding:16px}" +
        ".eg-box{background:#fff;border-radius:20px;max-width:380px;width:100%;padding:24px;font-family:inherit;box-shadow:0 20px 50px rgba(0,0,0,.25);text-align:center}" +
        ".eg-box h3{margin:8px 0 6px;font-size:20px;color:#0f2342}.eg-box p{margin:6px 0;color:#5b6b82;font-size:14px}" +
        ".eg-price{font-size:34px;font-weight:800;color:#0f2342;margin:14px 0 4px}" +
        ".eg-btn{width:100%;border:0;border-radius:12px;padding:13px;font-size:15px;font-weight:700;cursor:pointer;margin-top:10px}" +
        ".eg-pay{background:#2563eb;color:#fff}.eg-pay[disabled]{opacity:.6}.eg-cancel{background:#eef2f7;color:#334155}" +
        ".eg-msg{min-height:18px;font-size:13px;margin-top:8px}";
      document.head.appendChild(st);
    }
    const bg = document.createElement("div");
    bg.className = "eg-bg";
    bg.innerHTML =
      '<div class="eg-box"><div style="font-size:38px">🔒</div>' +
      "<h3>Unlock " + name.replace(/</g, "&lt;") + "</h3>" +
      "<p>You are enrolled in <b>" + String(state.enrolled || "").replace(/</g, "&lt;") + "</b>. Pay once to prepare for this exam too: syllabus, PYQs and mock tests.</p>" +
      '<div class="eg-price">₹' + state.price + '</div><p>One-time payment</p>' +
      '<button class="eg-btn eg-pay">Pay ₹' + state.price + ' &amp; Unlock</button>' +
      '<button class="eg-btn eg-cancel">Not now</button><div class="eg-msg"></div></div>';
    document.body.appendChild(bg);
    const msg = bg.querySelector(".eg-msg"), pay = bg.querySelector(".eg-pay");
    const close = () => bg.remove();
    bg.querySelector(".eg-cancel").onclick = close;
    bg.addEventListener("click", e => { if (e.target === bg) close(); });
    pay.onclick = async () => {
      pay.disabled = true; msg.style.color = "#475569"; msg.textContent = "Processing...";
      try {
        const r = await fetch(API + "/payments/unlock-exam", {
          method: "POST",
          headers: { "Content-Type": "application/json", "X-Auth-Token": token() },
          body: JSON.stringify({ examName: name })
        });
        if (r.status === 501) throw new Error("Payments are not switched on yet. Please contact support.");
        if (!r.ok) throw new Error("Payment failed. Please try again.");
        const d = await r.json();
        state.allowed = (d.allowed || []).map(canon);
        lockOptions(sel);
        msg.style.color = "#15803d"; msg.textContent = "Unlocked! Opening " + name + "...";
        const target = [...sel.options].find(o => canon(o.value) === name);
        setTimeout(() => {
          close();
          if (target) { sel.value = target.value; sel.dispatchEvent(new Event("change")); }
        }, 700);
      } catch (err) {
        pay.disabled = false; msg.style.color = "#b91c1c"; msg.textContent = err.message;
      }
    };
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
      if (!state.lockEnabled) {
        prev = v;
        return;
      }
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
        sel.value = prev;
        showUnlockModal(v, sel);
        return;
      }
      prev = v;
    });

    // Some pages fill the dropdown after load; relock whenever options change.
    new MutationObserver(() => { if (!sel._guardBusy) lockOptions(sel); }).observe(sel, { childList: true });

    ready.then(() => {
      lockOptions(sel);
      if (!state.lockEnabled) {
        prev = sel.value;
        return;
      }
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

  window.ExamGuard = { attach, ready, isAllowed, state, showUnlockModal };
})();
