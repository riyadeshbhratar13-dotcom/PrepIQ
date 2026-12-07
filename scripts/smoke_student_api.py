#!/usr/bin/env python3
"""
Two-account smoke test for the student APIs (dashboard, profile/settings, achievements, syllabus).
Start the backend first (default http://localhost:8080), then:  python scripts/smoke_student_api.py [base_url]
Uses only the standard library. Creates two throw-away accounts with random emails.
"""
import json, sys, time, urllib.request, urllib.error

BASE = (sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080").rstrip("/")
fails = []


def call(method, path, token=None, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("X-Auth-Token", token)
    try:
        with urllib.request.urlopen(req) as r:
            raw = r.read().decode()
            return r.status, (json.loads(raw) if raw else {})
    except urllib.error.HTTPError as e:
        raw = e.read().decode()
        try:
            return e.code, json.loads(raw)
        except ValueError:
            return e.code, {"raw": raw}


def check(name, cond, extra=""):
    print(("PASS  " if cond else "FAIL  ") + name + ("" if cond else "   " + str(extra)))
    if not cond:
        fails.append(name)


def register(tag):
    email = f"smoke_{tag}_{int(time.time())}@example.com"
    st, r = call("POST", "/api/users/register", body={"fullName": f"Smoke {tag}", "email": email, "password": "Passw0rd!x"})
    assert st == 200, (st, r)
    return r["token"], r["user"]["id"], email


ta, ida, email_a = register("A")
tb, idb, email_b = register("B")

# --- auth: no token, no data
check("dashboard needs a token", call("GET", "/api/student/dashboard")[0] == 401)
check("old stats endpoint needs a token", call("GET", "/api/dashboard/stats")[0] == 401)
check("old progress endpoint needs a token", call("GET", f"/api/progress/{idb}/2")[0] == 401)

# --- Module 2: switch exam + variant, per account
st, r = call("PUT", "/api/me/exam", ta, {"examName": "MHT CET", "variant": "PCB"})
check("A selects MHT CET PCB", st == 200 and r.get("variant") == "PCB", r)
check("invalid MHT CET group rejected", call("PUT", "/api/me/exam", ta, {"examName": "MHT CET", "variant": "XYZ"})[0] == 400)
check("unknown exam rejected", call("PUT", "/api/me/exam", ta, {"examName": "Nope"})[0] == 400)
st, r = call("PUT", "/api/me/exam", tb, {"examName": "NEET"})
check("B selects NEET", st == 200, r)
da = call("GET", "/api/student/dashboard", ta)[1]
db_ = call("GET", "/api/student/dashboard", tb)[1]
check("A dashboard shows MHT CET / PCB", da.get("activeExam") == "MHT CET" and da.get("variant") == "PCB", da)
check("B dashboard shows NEET", db_.get("activeExam") == "NEET", db_)

# switching away and back keeps the variant
call("PUT", "/api/me/exam", ta, {"examName": "NEET"})
call("PUT", "/api/me/exam", ta, {"examName": "MHT CET"})
check("variant remembered after switching back", call("GET", "/api/student/dashboard", ta)[1].get("variant") == "PCB")

# --- Module 2: profile and settings
check("profile name saved", call("PUT", "/api/student/profile", ta, {"fullName": "Alice Smoke"})[1].get("fullName") == "Alice Smoke")
check("bad photo rejected", call("PUT", "/api/student/profile", ta, {"photo": "data:text/html;base64,AAAA"})[0] == 400)
check("settings saved", call("PUT", "/api/student/settings", ta, {"theme": "dark", "dailyStudyGoal": 5, "reminderEnabled": True, "streakUpdates": True, "reminderTime": "06:45"})[0] == 200)
check("bad reminder time rejected", call("PUT", "/api/student/settings", ta, {"reminderTime": "99:99"})[0] == 400)
sa = call("GET", "/api/student/settings", ta)[1]
sb = call("GET", "/api/student/settings", tb)[1]
check("A settings persisted", sa.get("theme") == "dark" and sa.get("dailyStudyGoal") == 5 and sa.get("reminderTime") == "06:45" and sa.get("streakUpdates") is True, sa)
check("B settings untouched", sb.get("theme") == "light" and sb.get("dailyStudyGoal") == 2, sb)
check("B profile name is B's", call("GET", "/api/student/profile", tb)[1].get("fullName") == "Smoke B")

# --- Module 4: syllabus per account / exam / variant
sy = call("GET", "/api/student/syllabus?exam=NEET", ta)[1]
subj = sy["subjects"][0]
chap = subj["chapters"][0]["name"]
st, r = call("PUT", "/api/student/syllabus/chapter", ta, {"exam": "NEET", "subject": subj["name"], "chapter": chap, "status": "Completed", "note": "done once"})
check("A completes a NEET chapter", st == 200 and r["completedChapters"] == 1 and r["percent"] > 0, r)
check("B's NEET syllabus unaffected", call("GET", "/api/student/syllabus?exam=NEET", tb)[1]["completedChapters"] == 0)
check("A's MHT CET syllabus unaffected", call("GET", "/api/student/syllabus?exam=MHT%20CET&variant=PCB", ta)[1]["completedChapters"] == 0)
check("invalid chapter rejected", call("PUT", "/api/student/syllabus/chapter", ta, {"exam": "NEET", "subject": subj["name"], "chapter": "nope", "status": "Completed"})[0] == 400)
check("invalid status rejected", call("PUT", "/api/student/syllabus/chapter", ta, {"exam": "NEET", "subject": subj["name"], "chapter": chap, "status": "Done"})[0] == 400)

# --- Module 4: GATE optional sections
check("XE with one section rejected", call("PUT", "/api/student/syllabus/gate-sections", ta, {"paper": "XE", "sections": ["XE1"]})[0] == 400)
check("XE with three sections rejected", call("PUT", "/api/student/syllabus/gate-sections", ta, {"paper": "XE", "sections": ["XE1", "XE2", "XE3"]})[0] == 400)
st, r = call("PUT", "/api/student/syllabus/gate-sections", ta, {"paper": "XE", "sections": ["XE1", "XE3"]})
check("XE with two sections saved", st == 200 and r["gateOptional"]["complete"], r)
check("XH needs exactly one", call("PUT", "/api/student/syllabus/gate-sections", ta, {"paper": "XH", "sections": ["XH1", "XH2"]})[0] == 400)
check("B's XE selection is separate", call("GET", "/api/student/syllabus?exam=GATE&variant=XE", tb)[1]["gateOptional"]["selected"] == [])

# --- Module 3 + 1: mock test result, achievements, view result
ach = call("GET", "/api/student/achievements", tb)[1]
check("new account has nothing unlocked", ach["unlockedCount"] == 0, ach)
check("flashcards stay Tracking Soon", all(a["status"] == "tracking_soon" and a["progress"] is None for a in ach["achievements"] if a["category"] in ("Flashcards", "Notes & Study Materials", "Mnemonics")))
st, r = call("POST", "/api/mock-test/submit", tb, {"userId": ida, "examId": 2, "score": 95, "correct": 19, "wrong": 1, "unattempted": 0, "totalQuestions": 20})
check("B submits a NEET test", st == 200, r)
check("bad result counts rejected", call("POST", "/api/mock-test/submit", tb, {"userId": idb, "examId": 2, "score": 150, "correct": 1, "wrong": 0, "unattempted": 0, "totalQuestions": 1})[0] == 400)
rid = r["result"]["id"]
ach_b = {a["id"]: a for a in call("GET", "/api/student/achievements", tb)[1]["achievements"]}
check("B unlocked First Step and Sharp Shooter", ach_b["first_test"]["status"] == "unlocked" and ach_b["sharp_shooter"]["status"] == "unlocked")
ach_a = {a["id"]: a for a in call("GET", "/api/student/achievements", ta)[1]["achievements"]}
check("A has none (userId in body is ignored)", ach_a["first_test"]["status"] == "locked", ach_a["first_test"])
check("B sees own result", call("GET", f"/api/student/results/{rid}", tb)[0] == 200)
check("A cannot view B's result", call("GET", f"/api/student/results/{rid}", ta)[0] == 404)
db_ = call("GET", "/api/student/dashboard", tb)[1]
check("B dashboard stats and recent activity", db_["stats"]["testsTaken"] == 1 and db_["stats"]["avgScore"] == 95 and len(db_["recentActivity"]) == 1, db_)
call("PUT", "/api/me/exam", tb, {"examName": "JEE Mains"})
check("results preserved after switching exam", call("GET", "/api/student/dashboard", tb)[1]["stats"]["testsTaken"] == 0
      and len(call("GET", "/api/student/results?exam=NEET", tb)[1]["results"]) == 1)

# --- variant preservation when submitting without userId / explicit variant
st, r = call("POST", "/api/mock-test/submit", ta, {"examName": "MHT CET", "score": 80, "correct": 16, "wrong": 4, "unattempted": 0, "totalQuestions": 20})
check("MHT CET submit without userId keeps saved PCB variant", st == 200 and r.get("result", {}).get("variant") == "PCB", r)

# --- Module 2: Change password & token invalidation
check("wrong current password rejected", call("POST", "/api/student/change-password", ta, {"currentPassword": "wrong", "newPassword": "NewPass!99"})[0] == 400)
st, r = call("POST", "/api/student/change-password", ta, {"currentPassword": "Passw0rd!x", "newPassword": "NewPass!99"})
check("change password succeeds with fresh token", st == 200 and bool(r.get("token")), r)
old_ta = ta
ta = r.get("token")
check("old token revoked after password change", call("GET", "/api/student/profile", old_ta)[0] == 401)
check("new token accesses profile", call("GET", "/api/student/profile", ta)[0] == 200)
check("new password works on login", call("POST", "/api/users/login", body={"email": email_a, "password": "NewPass!99"})[0] == 200)

# --- Auth: Forgot password via email verification code
st, r = call("POST", "/api/users/forgot-password", body={"email": email_b})
dev_code = r.get("devCode")
check("forgot password generates verification code", st == 200 and bool(dev_code), r)
check("wrong reset code rejected", call("POST", "/api/users/reset-password", body={"email": email_b, "code": "000000", "newPassword": "ResetPass!2"})[0] == 400)
st, r = call("POST", "/api/users/reset-password", body={"email": email_b, "code": dev_code, "newPassword": "ResetPass!2"})
check("reset password succeeds with code", st == 200, r)
check("B old token revoked after reset", call("GET", "/api/student/profile", tb)[0] == 401)
check("B old password fails login", call("POST", "/api/users/login", body={"email": email_b, "password": "Passw0rd!x"})[0] == 401)
check("B new password logs in", call("POST", "/api/users/login", body={"email": email_b, "password": "ResetPass!2"})[0] == 200)

print("\n%d check(s) failed" % len(fails) if fails else "\nAll checks passed")
sys.exit(1 if fails else 0)
