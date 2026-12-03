/* =====================================
   PIXIEIQ - EXAM-WISE AUTOMATIC STUDY STREAK SYSTEM
   With Pixie Celebration Event
   ===================================== */

(function () {
    "use strict";

    // Get logged-in student's email
    function getStudentEmail() {
        return (
            localStorage.getItem("studentEmail") ||
            "guest"
        ).trim().toLowerCase();
    }

    // Convert exam name into a consistent ID
    function normalizeExam(exam) {
        if (exam && typeof exam === "object") {
            exam =
                exam.examName ||
                exam.exam ||
                exam.name ||
                exam.title ||
                exam.value ||
                "";
        }

        return String(exam || "general")
            .trim()
            .toLowerCase()
            .replace(/\s+/g, "-");
    }

    // Get currently selected exam
    function getSelectedExam() {
        const email = getStudentEmail();

        const possibleKeys = [
            "examiq_selected_exam",
            "activePrepIQExam",
            "selectedExam",
            "selectedExam_" + email
        ];

        for (const key of possibleKeys) {
            const value = localStorage.getItem(key);

            if (!value) continue;

            try {
                const parsed = JSON.parse(value);

                if (parsed && typeof parsed === "object") {
                    const exam =
                        parsed.examName ||
                        parsed.exam ||
                        parsed.name ||
                        parsed.title ||
                        parsed.value;

                    if (exam) return normalizeExam(exam);
                }
            } catch (error) {
                // Value is probably a normal string
            }

            if (value.trim()) {
                return normalizeExam(value);
            }
        }

        return "general";
    }

    // Exam-wise storage key
    function getStorageKey(examName) {
        const email = getStudentEmail();
        const exam = normalizeExam(examName || getSelectedExam());

        return (
            "prepiq_streak_" +
            encodeURIComponent(email) +
            "_" +
            encodeURIComponent(exam)
        );
    }

    // Get old streak storage key
    function getLegacyStorageKey() {
        return "prepiq_streak_" +
            encodeURIComponent(getStudentEmail());
    }

    // Migration marker
    function getMigrationKey() {
        return "prepiq_streak_migrated_" +
            encodeURIComponent(getStudentEmail());
    }

    // Today's local date
    function getToday() {
        const now = new Date();

        const year = now.getFullYear();
        const month = String(now.getMonth() + 1).padStart(2, "0");
        const day = String(now.getDate()).padStart(2, "0");

        return `${year}-${month}-${day}`;
    }

    // Convert date into a number
    function dateToNumber(dateString) {
        const parts = dateString.split("-").map(Number);

        return Date.UTC(
            parts[0],
            parts[1] - 1,
            parts[2]
        ) / 86400000;
    }

    // Convert number back into YYYY-MM-DD
    function numberToDate(number) {
        const date = new Date(number * 86400000);

        return (
            date.getUTCFullYear() + "-" +
            String(date.getUTCMonth() + 1).padStart(2, "0") + "-" +
            String(date.getUTCDate()).padStart(2, "0")
        );
    }

    // Create empty streak data
    function getEmptyData() {
        return {
            activityDates: [],
            unfreezeCount: 0,
            lastUnfreezeDate: null
        };
    }

    // Read streak data for a particular exam
    function readExamData(examName) {
        try {
            const saved = JSON.parse(
                localStorage.getItem(getStorageKey(examName)) || "{}"
            );

            return {
                activityDates: Array.isArray(saved.activityDates)
                    ? [...new Set(saved.activityDates)]
                        .filter(date => /^\d{4}-\d{2}-\d{2}$/.test(date))
                        .sort()
                    : [],

                unfreezeCount: Number(saved.unfreezeCount) || 0,

                lastUnfreezeDate: saved.lastUnfreezeDate || null
            };

        } catch (error) {
            return getEmptyData();
        }
    }

    // Migrate old student-wide streak to the currently selected exam
    function migrateLegacyData() {
        const migrationKey = getMigrationKey();

        if (localStorage.getItem(migrationKey) === "true") {
            return;
        }

        const currentExamKey = getStorageKey(getSelectedExam());

        // Do not overwrite existing exam-wise data
        if (localStorage.getItem(currentExamKey)) {
            localStorage.setItem(migrationKey, "true");
            return;
        }

        try {
            const oldData = JSON.parse(
                localStorage.getItem(getLegacyStorageKey()) || "{}"
            );

            if (
                oldData &&
                Array.isArray(oldData.activityDates) &&
                oldData.activityDates.length > 0
            ) {
                const migratedData = {
                    activityDates: [
                        ...new Set(oldData.activityDates)
                    ].sort(),

                    unfreezeCount: Number(oldData.unfreezeCount) || 0,

                    lastUnfreezeDate: oldData.lastUnfreezeDate || null
                };

                localStorage.setItem(
                    currentExamKey,
                    JSON.stringify(migratedData)
                );

                console.log(
                    "PixieIQ: Previous streak migrated to",
                    getSelectedExam()
                );
            }

        } catch (error) {
            console.warn("Streak migration failed:", error);
        }

        localStorage.setItem(migrationKey, "true");
    }

    // Load saved streak data
    function getSavedData(examName) {
        migrateLegacyData();

        return readExamData(examName || getSelectedExam());
    }

    // Save exam-wise streak data
    function saveData(data, examName) {
        localStorage.setItem(
            getStorageKey(examName || getSelectedExam()),
            JSON.stringify(data)
        );
    }

    // Get activity for the latest seven days
    function getWeekActivity(dates) {
        const result = [];
        const today = new Date();

        for (let i = 6; i >= 0; i--) {
            const date = new Date(today);

            date.setDate(today.getDate() - i);

            const year = date.getFullYear();
            const month = String(date.getMonth() + 1).padStart(2, "0");
            const day = String(date.getDate()).padStart(2, "0");

            const dateString = `${year}-${month}-${day}`;

            result.push({
                date: dateString,
                day: date.toLocaleDateString("en-US", {
                    weekday: "short"
                }),
                studied: dates.includes(dateString),
                isToday: i === 0
            });
        }

        return result;
    }

    // Calculate streak for a particular exam
    function calculateStreak(examName) {
        const exam = normalizeExam(examName || getSelectedExam());
        const data = getSavedData(exam);
        const dates = data.activityDates;
        const today = getToday();

        if (dates.length === 0) {
            return {
                exam: exam,
                currentStreak: 0,
                bestStreak: 0,
                studiedToday: false,
                lastStudyDate: null,
                activityDates: [],
                unfreezeCount: data.unfreezeCount,
                lastUnfreezeDate: data.lastUnfreezeDate,
                weekActivity: getWeekActivity([])
            };
        }

        const todayNumber = dateToNumber(today);
        const lastDate = dates[dates.length - 1];
        const lastNumber = dateToNumber(lastDate);

        const studiedToday = dates.includes(today);

        let currentStreak = 0;
        let bestStreak = 0;
        let segmentCount = 0;
        let previousNumber = null;

        dates.forEach(date => {
            const currentNumber = dateToNumber(date);

            // One missed day is allowed
            if (
                previousNumber !== null &&
                currentNumber - previousNumber > 2
            ) {
                bestStreak = Math.max(
                    bestStreak,
                    segmentCount
                );

                segmentCount = 0;
            }

            segmentCount++;
            previousNumber = currentNumber;
        });

        bestStreak = Math.max(bestStreak, segmentCount);

        // Preserve existing one-day grace rule
        if (todayNumber - lastNumber <= 2) {
            currentStreak = segmentCount;
        }

        return {
            exam: exam,
            currentStreak: currentStreak,
            bestStreak: bestStreak,
            studiedToday: studiedToday,
            lastStudyDate: lastDate,
            activityDates: dates,
            unfreezeCount: data.unfreezeCount,
            lastUnfreezeDate: data.lastUnfreezeDate,
            weekActivity: getWeekActivity(dates)
        };
    }

    // Send updated streak information to the dashboard
    function notifyDashboard(activityType, exam, streak, newStudyDay) {
        try {
            window.dispatchEvent(
                new CustomEvent("pixieiq:streak-updated", {
                    detail: {
                        activityType: activityType,
                        exam: exam,
                        streak: streak,
                        newStudyDay: newStudyDay,
                        completedAt: new Date().toISOString()
                    }
                })
            );
        } catch (error) {
            console.warn(
                "PixieIQ: Could not send streak celebration event.",
                error
            );
        }
    }

    // Record a meaningful study activity
    function trackStudyActivity(activityType, examName) {
        const validActivities = [
            "syllabus",
            "mock-test",
            "pyq",
            "answer-evaluation",
            "current-affairs"
        ];

        if (!validActivities.includes(activityType)) {
            console.warn(
                "Invalid PixieIQ study activity:",
                activityType
            );

            return calculateStreak(examName);
        }

        const exam = normalizeExam(examName || getSelectedExam());
        const data = getSavedData(exam);
        const today = getToday();

        // Multiple activities on one day count only once
        const newStudyDay = !data.activityDates.includes(today);

        if (newStudyDay) {
            data.activityDates.push(today);
            data.activityDates.sort();

            saveData(data, exam);
        }

        const updatedStreak = calculateStreak(exam);

        console.log(
            "PixieIQ streak activity recorded:",
            activityType,
            "Exam:",
            exam,
            "New study day:",
            newStudyDay
        );

        // Notify dashboard after every valid completed activity.
        // The streak date itself is still recorded only once per day.
        notifyDashboard(
            activityType,
            exam,
            updatedStreak,
            newStudyDay
        );

        return updatedStreak;
    }

    // =====================================
    // STREAK UNFREEZE FEATURE
    // =====================================

    function useStreakUnfreeze(examName) {
        const exam = normalizeExam(examName || getSelectedExam());
        const data = getSavedData(exam);
        const today = getToday();

        if (data.activityDates.length === 0) {
            return {
                success: false,
                message: "You don't have a previous streak to restore.",
                streak: calculateStreak(exam)
            };
        }

        const lastDate = data.activityDates[
            data.activityDates.length - 1
        ];

        const todayNumber = dateToNumber(today);
        const lastNumber = dateToNumber(lastDate);
        const daysSinceActivity = todayNumber - lastNumber;

        if (data.activityDates.includes(today)) {
            return {
                success: false,
                message: "You've already studied today. No unfreeze is needed.",
                streak: calculateStreak(exam)
            };
        }

        // Unfreeze is available only when the streak
        // has been broken by exactly one extra missed day
        if (daysSinceActivity !== 3) {
            return {
                success: false,
                message: "Unfreeze is available only when you've missed one extra day beyond your grace period.",
                streak: calculateStreak(exam)
            };
        }

        // Restore the streak by filling yesterday
        const restoreDate = numberToDate(lastNumber + 2);

        if (data.activityDates.includes(restoreDate)) {
            return {
                success: false,
                message: "This date has already been restored.",
                streak: calculateStreak(exam)
            };
        }

        data.activityDates.push(restoreDate);
        data.activityDates = [...new Set(data.activityDates)].sort();

        data.unfreezeCount += 1;
        data.lastUnfreezeDate = today;

        saveData(data, exam);

        console.log(
            "PixieIQ: Streak unfrozen for exam:",
            exam
        );

        return {
            success: true,
            message: "Your streak has been restored successfully!",
            streak: calculateStreak(exam)
        };
    }

    // =====================================
    // PUBLIC FUNCTIONS
    // =====================================

    window.trackStudyActivity = trackStudyActivity;

    // Returns selected exam's streak
    window.getPrepIQStreak = calculateStreak;

    // Get streak for a specific exam
    window.getPrepIQStreakForExam = function (examName) {
        return calculateStreak(examName);
    };

    // Get weekly activity for selected exam
    window.getPrepIQWeekActivity = function () {
        return calculateStreak().weekActivity;
    };

    // Get weekly activity for a specific exam
    window.getPrepIQWeekActivityForExam = function (examName) {
        return calculateStreak(examName).weekActivity;
    };

    // Get currently selected exam
    window.getPrepIQSelectedExam = getSelectedExam;

    // Use the Streak Unfreeze feature
    window.usePrepIQStreakUnfreeze = useStreakUnfreeze;

    console.log(
        "PixieIQ streak system loaded for exam:",
        getSelectedExam()
    );

})();