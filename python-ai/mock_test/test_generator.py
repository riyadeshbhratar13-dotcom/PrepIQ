"""
Mock test generation module for ExamIQ AI service.
Selects questions with mixed difficulty for a given exam.
"""

import random


def generate_mock_test(exam_id, question_count=20, student_level="medium"):
    """
    Generate a mock test with mixed difficulty questions.

    Args:
        exam_id: The exam identifier
        question_count: Number of questions to generate (default 20)
        student_level: Student's proficiency level (easy, medium, hard)

    Returns:
        List of question dictionaries
    """
    try:
        question_count = max(1, int(question_count or 20))
    except (TypeError, ValueError):
        question_count = 20

    # Difficulty distribution based on student level
    if student_level == "easy":
        easy_pct, medium_pct = 60, 30
    elif student_level == "hard":
        easy_pct, medium_pct = 10, 30
    else:
        easy_pct, medium_pct = 40, 40

    easy_count = max(1, int(round(question_count * easy_pct / 100)))
    medium_count = max(1, int(round(question_count * medium_pct / 100)))
    hard_count = max(0, question_count - easy_count - medium_count)

    # Fetch from MySQL via utils.database when available
    from utils.database import get_questions_by_exam
    all_questions = get_questions_by_exam(exam_id)

    # Fallback / top-up sample questions if DB empty or has fewer than requested
    if not all_questions:
        all_questions = _sample_questions(exam_id)
    elif len(all_questions) < question_count:
        existing_texts = {q.get("question") for q in all_questions}
        for sq in _sample_questions(exam_id):
            if sq.get("question") not in existing_texts:
                all_questions.append(sq)

    easy = [q for q in all_questions if str(q.get("difficulty", "")).upper() == "EASY"]
    medium = [q for q in all_questions if str(q.get("difficulty", "")).upper() == "MEDIUM"]
    hard = [q for q in all_questions if str(q.get("difficulty", "")).upper() == "HARD"]

    random.shuffle(easy)
    random.shuffle(medium)
    random.shuffle(hard)

    selected = []
    selected.extend(easy[:easy_count])
    selected.extend(medium[:medium_count])
    selected.extend(hard[:hard_count])

    # Fill remaining
    if len(selected) < question_count:
        selected_ids = {id(q) for q in selected}
        remaining = [q for q in all_questions if id(q) not in selected_ids]
        random.shuffle(remaining)
        selected.extend(remaining[:question_count - len(selected)])

    random.shuffle(selected)
    return selected[:question_count]


def _make_q(qid, exam_id, question, opts, correct_idx, topic, difficulty):
    return {
        "id": qid,
        "examId": exam_id,
        "question": question,
        "optionA": opts[0],
        "optionB": opts[1],
        "optionC": opts[2],
        "optionD": opts[3],
        "options": list(opts),
        "correctAnswer": correct_idx,
        "topic": topic,
        "difficulty": difficulty,
    }


def _sample_questions(exam_id):
    """Fallback curated questions per exam when database is unavailable."""
    try:
        eid = int(exam_id)
    except (TypeError, ValueError):
        eid = 1

    bank = {
        1: [
            ("What is the derivative of x^2 with respect to x?", ["x", "2x", "2x^2", "x^2"], 1, "Mathematics - Calculus", "EASY"),
            ("Which of the following is a scalar quantity?", ["Force", "Velocity", "Mass", "Acceleration"], 2, "Physics - Mechanics", "EASY"),
            ("The atomic number of Carbon is?", ["4", "6", "8", "12"], 1, "Chemistry - Inorganic Chemistry", "EASY"),
            ("Solve: 2x + 5 = 15", ["x = 3", "x = 5", "x = 7", "x = 10"], 1, "Mathematics - Algebra", "EASY"),
            ("Unit of force in SI system is?", ["Newton", "Joule", "Watt", "Pascal"], 0, "Physics - Mechanics", "EASY"),
            ("What is the integral of 1/x dx?", ["ln|x| + C", "1/x^2 + C", "x + C", "e^x + C"], 0, "Mathematics - Calculus", "MEDIUM"),
            ("Which gas is known as laughing gas?", ["CO2", "N2O", "NO2", "SO2"], 1, "Chemistry - Inorganic Chemistry", "MEDIUM"),
            ("Ohm's law states V = ?", ["IR", "I/R", "R/I", "I + R"], 0, "Physics - Electrodynamics", "MEDIUM"),
            ("The pH of pure water at 25°C is?", ["0", "7", "14", "1"], 1, "Chemistry - Physical Chemistry", "MEDIUM"),
            ("Projectile motion path (neglecting air resistance) is?", ["Linear", "Circular", "Parabolic", "Elliptical"], 2, "Physics - Mechanics", "MEDIUM"),
            ("Find the roots of x^2 - 5x + 6 = 0", ["x = 1, 6", "x = 2, 3", "x = -2, -3", "x = 5, 6"], 1, "Mathematics - Algebra", "MEDIUM"),
            ("The speed of light in vacuum is approximately?", ["3 x 10^8 m/s", "3 x 10^6 m/s", "3 x 10^10 m/s", "3 x 10^4 m/s"], 0, "Physics - Optics", "HARD"),
            ("Quantum number that describes orbital shape is?", ["n", "l", "m", "s"], 1, "Physics - Modern Physics", "HARD"),
            ("IUPAC name of CH3COOH is?", ["Methanoic Acid", "Ethanol", "Ethanoic Acid", "Propanone"], 2, "Chemistry - Organic Chemistry", "HARD"),
            ("Eigenvalues of a 2x2 identity matrix are?", ["0, 0", "1, 1", "1, 0", "2, 2"], 1, "Mathematics - Algebra", "HARD"),
            ("Second law of thermodynamics deals with?", ["Energy conservation", "Entropy", "Temperature", "Pressure"], 1, "Physics - Modern Physics", "HARD"),
            ("Slope of the line 3x - y + 7 = 0 is?", ["-3", "3", "1/3", "7"], 1, "Mathematics - Coordinate Geometry", "EASY"),
            ("Which lens corrects myopia (nearsightedness)?", ["Convex", "Concave", "Bifocal", "Cylindrical"], 1, "Physics - Optics", "EASY"),
            ("Hybridization of carbon in methane (CH4) is?", ["sp", "sp2", "sp3", "dsp2"], 2, "Chemistry - Organic Chemistry", "MEDIUM"),
            ("Value of lim(x->0) (sin x)/x is?", ["0", "1", "Infinity", "-1"], 1, "Mathematics - Calculus", "EASY"),
        ],
        2: [
            ("Which organelle is known as the powerhouse of the cell?", ["Nucleus", "Mitochondria", "Golgi apparatus", "Ribosome"], 1, "Biology - Cell Biology", "EASY"),
            ("DNA replication occurs in which phase of cell cycle?", ["G1 phase", "S phase", "G2 phase", "M phase"], 1, "Biology - Genetics", "MEDIUM"),
            ("Which vitamin is essential for blood clotting?", ["Vitamin A", "Vitamin C", "Vitamin D", "Vitamin K"], 3, "Biology - Cell Biology", "EASY"),
            ("Site of photosynthesis in plant cells is?", ["Mitochondria", "Chloroplast", "Nucleus", "Vacuole"], 1, "Biology - Ecology", "EASY"),
            ("Which bond links amino acids together?", ["Glycosidic", "Peptide", "Hydrogen", "Phosphodiester"], 1, "Chemistry - Organic Chemistry", "MEDIUM"),
            ("Normal human blood pH is approximately?", ["5.4", "6.4", "7.4", "8.4"], 2, "Chemistry - Inorganic Chemistry", "EASY"),
            ("SI unit of electric charge is?", ["Ampere", "Volt", "Coulomb", "Tesla"], 2, "Physics - Mechanics", "EASY"),
            ("Power of a lens of focal length 50 cm is?", ["+0.5 D", "+2 D", "-2 D", "+5 D"], 1, "Physics - Optics", "MEDIUM"),
            ("Who proposed the chromosomal theory of inheritance?", ["Mendel", "Sutton and Boveri", "Darwin", "Watson"], 1, "Biology - Genetics", "HARD"),
            ("Pyramid of energy in an ecosystem is always?", ["Inverted", "Upright", "Spindle-shaped", "Variable"], 1, "Biology - Ecology", "MEDIUM"),
        ],
        3: [
            ("Convert 72 km/h into m/s:", ["15 m/s", "20 m/s", "25 m/s", "30 m/s"], 1, "Quantitative Aptitude", "EASY"),
            ("Find the next term: 2, 6, 12, 20, 30, ?", ["36", "40", "42", "44"], 2, "Reasoning", "MEDIUM"),
            ("Synonym of ABUNDANT is:", ["Scarce", "Plentiful", "Brief", "Weak"], 1, "English Comprehension", "EASY"),
            ("Article 14 of the Indian Constitution guarantees:", ["Right to Freedom", "Equality before Law", "Right to Education", "Right to Property"], 1, "General Awareness", "MEDIUM"),
            ("Simple interest on Rs. 1000 at 10% p.a. for 2 years is:", ["Rs. 100", "Rs. 150", "Rs. 200", "Rs. 250"], 2, "Quantitative Aptitude", "EASY"),
            ("If A:B = 2:3 and B:C = 4:5, find A:B:C:", ["8:12:15", "2:3:5", "4:6:5", "6:9:10"], 0, "Quantitative Aptitude", "MEDIUM"),
            ("Antonym of TRANSPARENT is:", ["Clear", "Lucid", "Opaque", "Bright"], 2, "English Comprehension", "EASY"),
            ("Which planet is known as the Red Planet?", ["Venus", "Mars", "Jupiter", "Saturn"], 1, "General Awareness", "EASY"),
        ],
        4: [
            ("Which river is called the Sorrow of Bihar?", ["Ganga", "Kosi", "Damodar", "Son"], 1, "Geography", "EASY"),
            ("Who presided over the 1929 Lahore Session of INC?", ["Gandhi", "Jawaharlal Nehru", "Sardar Patel", "Bose"], 1, "History", "MEDIUM"),
            ("Anti-Defection Law is in which Schedule?", ["8th", "9th", "10th", "11th"], 2, "Polity", "MEDIUM"),
            ("Repo rate is the rate at which:", ["Banks lend to public", "RBI lends short-term funds to banks", "Banks lend to RBI", "Public buys bonds"], 1, "Economy", "MEDIUM"),
            ("Montreal Protocol is associated with protection of:", ["Wetlands", "Ozone layer", "Coral reefs", "Endangered species"], 1, "Environment", "EASY"),
            ("ISRO's Chandrayaan-3 landed near which lunar region?", ["North Pole", "South Pole", "Equatorial belt", "Sea of Tranquility"], 1, "Science & Technology", "EASY"),
            ("Dandi March in 1930 started from:", ["Champaran", "Sabarmati Ashram", "Wardha", "Bardoli"], 1, "History", "EASY"),
            ("Which Article deals with Money Bills in India?", ["Article 108", "Article 110", "Article 112", "Article 123"], 1, "Polity", "HARD"),
        ],
    }

    base = bank.get(eid, bank[1])
    questions = []
    idx = 1
    while len(questions) < 20:
        for q_text, opts, ans, topic, diff in base:
            questions.append(_make_q(idx, eid, q_text, opts, ans, topic, diff))
            idx += 1
            if len(questions) >= 20:
                break
    return questions
