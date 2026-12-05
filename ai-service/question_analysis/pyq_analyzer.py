"""
Detailed PYQ (Previous Year Question) paper analyzer for ExamIQ Admin Portal (PixieIQ).
Parses multi-paper question sets, classifies chapters, clusters repeated questions,
and computes summary, chapter-wise, and repeated-question breakdowns.
"""

from difflib import SequenceMatcher
import re

from question_analysis.question_classifier import classify_question
from question_analysis.similarity_detector import detect_similarity

STOPWORDS = {
    "a", "an", "the", "is", "are", "was", "were", "be", "been", "being",
    "of", "in", "on", "at", "to", "for", "with", "by", "from", "and", "or",
    "what", "which", "how", "why", "when", "where", "define", "explain",
    "describe", "discuss", "write", "short", "note", "notes", "briefly",
    "state", "list", "give", "an", "example", "examples", "its", "their",
    "following", "between", "difference", "differentiate", "compare"
}

CHAPTER_KEYWORDS = {
    "Machine Learning": [
        "machine learning", "supervised learning", "unsupervised learning",
        "reinforcement learning", "regression", "linear regression", "logistic regression",
        "classification", "clustering", "k-means", "knn", "decision tree",
        "random forest", "support vector", "svm", "naive bayes", "overfitting",
        "underfitting", "bias-variance", "gradient descent", "feature selection", "pca"
    ],
    "Neural Networks": [
        "neural network", "artificial neural", "ann", "perceptron", "backpropagation",
        "activation function", "sigmoid", "relu", "softmax", "hidden layer",
        "convolutional", "cnn", "recurrent", "rnn", "lstm", "deep learning",
        "hebbian", "hopfield", "kohonen", "self-organizing map", "mlp"
    ],
    "Fuzzy Logic": [
        "fuzzy", "membership function", "fuzzification", "defuzzification",
        "crisp set", "fuzzy set", "mamdani", "sugeno", "takagi", "linguistic variable",
        "fuzzy inference", "fuzzy rule", "alpha cut", "centroid method"
    ],
    "Genetic Algorithms": [
        "genetic algorithm", "chromosome", "crossover", "mutation", "fitness function",
        "roulette wheel", "tournament selection", "elitism", "encoding", "population",
        "schema theorem", "offspring", "reproduction"
    ],
    "Physics": [
        "force", "velocity", "acceleration", "newton", "thermodynamics", "entropy",
        "optics", "wave", "electric", "magnetic", "quantum", "projectile", "kinematics"
    ],
    "Chemistry": [
        "atom", "molecule", "chemical", "organic", "inorganic", "acid", "base",
        "ph", "iupac", "polymer", "equilibrium", "oxidation", "reduction", "bond"
    ],
    "Mathematics": [
        "derivative", "integral", "matrix", "eigenvalue", "calculus", "differential",
        "probability", "vector", "trigonometry", "polynomial", "equation", "determinant"
    ],
    "Biology": [
        "cell", "dna", "rna", "gene", "enzyme", "photosynthesis", "mitochondria",
        "respiration", "genetics", "ecology", "vitamin", "protein"
    ],
    "DBMS & SQL": [
        "database", "sql", "normalization", "acid property", "transaction", "b-tree",
        "er diagram", "relational", "primary key", "foreign key", "deadlock"
    ],
    "Operating Systems": [
        "operating system", "scheduling", "semaphore", "deadlock", "paging",
        "virtual memory", "process", "thread", "mutex", "cpu scheduling"
    ]
}

QUESTION_NUM_EXTRACT_RE = re.compile(
    r"^\s*(?:Q\.?\s*(\d+)\s*[.)\-:]?|Question\s*(\d+)\s*[.)\-:]?|\((\d+)\)\s*[.\-:]?|(\d+)[.)])\s*(.+)$",
    re.IGNORECASE
)
EXPLICIT_CHAPTER_RE = re.compile(
    r"(?:\[(?:Chapter|Topic)\s*:\s*([^\]]+)\]|(?:^|\|)\s*Chapter\s*:\s*([^|\n]+))",
    re.IGNORECASE
)


def _strip_question_prefix(text):
    return re.sub(
        r"^\s*(?:Q\.?\s*\d+|Question\s*\d+|\(\d+\)|\d+)[.)\-:\s]*",
        "",
        text or "",
        flags=re.IGNORECASE
    ).lstrip(".:-) ").strip()


def _normalize_for_similarity(text):
    cleaned = _strip_question_prefix(text)
    cleaned = EXPLICIT_CHAPTER_RE.sub("", cleaned)
    tokens = re.findall(r"[a-z0-9]+", cleaned.lower())
    content_tokens = [t for t in tokens if t not in STOPWORDS]
    return tokens, content_tokens


def _question_similarity(q1, q2):
    """Combines core content token Jaccard, full token Jaccard, and sequence ratio."""
    tokens1, core1 = _normalize_for_similarity(q1)
    tokens2, core2 = _normalize_for_similarity(q2)

    if not tokens1 or not tokens2:
        return 0.0

    set1 = set(core1 or tokens1)
    set2 = set(core2 or tokens2)
    if set1 == set2:
        return 1.0

    core_jaccard = len(set1 & set2) / max(1, len(set1 | set2))
    raw_jaccard = detect_similarity(" ".join(tokens1), " ".join(tokens2))
    seq_ratio = SequenceMatcher(None, " ".join(sorted(set1)), " ".join(sorted(set2))).ratio()

    return round(max(core_jaccard, (0.55 * core_jaccard) + (0.25 * seq_ratio) + (0.20 * raw_jaccard)), 4)


def _classify_chapter(text, explicit_chapter=None, custom_keywords=None):
    if explicit_chapter and str(explicit_chapter).strip():
        return str(explicit_chapter).strip()

    match = EXPLICIT_CHAPTER_RE.search(text or "")
    if match:
        found = (match.group(1) or match.group(2) or "").strip()
        if found:
            return found

    lowered = (text or "").lower()

    if isinstance(custom_keywords, dict):
        for chapter_name, keywords in custom_keywords.items():
            if any(str(kw).lower() in lowered for kw in (keywords or [])):
                return str(chapter_name)

    for chapter_name, keywords in CHAPTER_KEYWORDS.items():
        if any(kw in lowered for kw in keywords):
            return chapter_name

    fallback = classify_question(text or "")
    return fallback.get("topic", "General")


def _extract_questions_from_text(raw_text):
    """Splits extracted PDF or pasted exam paper text into numbered questions."""
    if not raw_text or not str(raw_text).strip():
        return []

    lines = []
    for raw_line in str(raw_text).splitlines():
        line = raw_line.strip()
        if not line:
            lines.append("")
            continue
        if re.match(r"^---\s*Page\s+\d+\s*---$", line, re.IGNORECASE):
            continue
        if re.search(r"Keep practising on the ExamGOAL|pdf\.questions\.examgoal", line, re.IGNORECASE):
            continue
        lines.append(line)

    parsed = []
    current_num = None
    current_parts = []

    for line in lines:
        if not line:
            if current_parts and current_num is None:
                body = " ".join(current_parts).strip()
                if len(body) >= 12:
                    parsed.append({"questionNo": f"Q.{len(parsed) + 1}", "text": body})
                current_parts = []
            continue

        num_match = QUESTION_NUM_EXTRACT_RE.match(line)
        if num_match:
            if current_parts:
                body = " ".join(current_parts).strip()
                if len(body) >= 8:
                    q_label = current_num or f"Q.{len(parsed) + 1}"
                    parsed.append({"questionNo": q_label, "text": body})
            num = next((g for g in num_match.groups()[:4] if g), str(len(parsed) + 1))
            current_num = f"Q.{num}"
            current_parts = [num_match.group(5).strip()]
        else:
            if current_parts:
                current_parts.append(line)
            else:
                current_parts = [line]

    if current_parts:
        body = " ".join(current_parts).strip()
        if len(body) >= 8:
            q_label = current_num or f"Q.{len(parsed) + 1}"
            parsed.append({"questionNo": q_label, "text": body})

    # Fallback: if no numbered prefixes were found and text came in as one long paragraph, split on '?'
    if len(parsed) == 1 and "?" in parsed[0]["text"] and current_num is None:
        sentences = [s.strip() for s in re.split(r"(?<=\?)\s+", parsed[0]["text"]) if len(s.strip()) >= 10]
        if len(sentences) > 1:
            return [{"questionNo": f"Q.{idx + 1}", "text": s} for idx, s in enumerate(sentences)]

    return parsed


def analyze_pyq_papers(papers, similarity_threshold=0.58, custom_chapters=None):
    """
    Analyzes a list of PYQ papers and returns PixieIQ summary metrics,
    chapter-wise breakdown, and repeated question clusters.
    """
    if not isinstance(papers, list):
        papers = []

    try:
        threshold = min(0.95, max(0.35, float(similarity_threshold)))
    except (TypeError, ValueError):
        threshold = 0.58

    all_instances = []
    papers_analysed = 0

    for paper_idx, paper in enumerate(papers, start=1):
        if not isinstance(paper, dict):
            continue

        year = str(paper.get("year") or "").strip()
        if not year:
            year_match = re.search(r"(20\d{2}|19\d{2})", str(paper.get("paperName") or paper.get("name") or ""))
            year = year_match.group(1) if year_match else f"Paper {paper_idx}"

        paper_name = str(paper.get("paperName") or paper.get("name") or f"Paper {paper_idx}").strip()
        explicit_questions = paper.get("questions")

        extracted_list = []
        if isinstance(explicit_questions, list) and explicit_questions:
            for q_idx, item in enumerate(explicit_questions, start=1):
                if isinstance(item, str):
                    text = item.strip()
                    if text:
                        extracted_list.append({
                            "questionNo": f"Q.{q_idx}",
                            "text": text,
                            "chapter": paper.get("chapter")
                        })
                elif isinstance(item, dict):
                    text = str(item.get("text") or item.get("question") or "").strip()
                    if text:
                        extracted_list.append({
                            "questionNo": str(item.get("questionNo") or f"Q.{q_idx}"),
                            "text": text,
                            "chapter": item.get("chapter") or item.get("topic") or paper.get("chapter")
                        })
        else:
            extracted_list = _extract_questions_from_text(paper.get("text") or "")

        if not extracted_list:
            continue

        papers_analysed += 1
        for q_idx, item in enumerate(extracted_list, start=1):
            clean_text = EXPLICIT_CHAPTER_RE.sub("", _strip_question_prefix(item["text"])).strip()
            if not clean_text:
                continue
            chapter = _classify_chapter(item["text"], item.get("chapter"), custom_chapters)
            q_no = str(item.get("questionNo") or f"Q.{q_idx}")
            if not q_no.upper().startswith("Q"):
                q_no = f"Q.{q_no}"
            all_instances.append({
                "paperIndex": paper_idx,
                "year": year,
                "paperName": paper_name,
                "questionNo": q_no,
                "text": clean_text,
                "chapter": chapter,
                "location": f"{year} – {paper_name} – {q_no}"
            })

    # Cluster semantically/textually similar questions into distinct concept groups
    clusters = []
    for inst in all_instances:
        best_cluster = None
        best_score = 0.0
        for cluster in clusters:
            score = _question_similarity(inst["text"], cluster["representative"])
            if score >= threshold and score > best_score:
                best_score = score
                best_cluster = cluster

        if best_cluster is not None:
            best_cluster["items"].append({**inst, "similarity": best_score})
        else:
            clusters.append({
                "representative": inst["text"],
                "chapter": inst["chapter"],
                "items": [{**inst, "similarity": 1.0}]
            })

    total_questions = len(all_instances)
    unique_questions = len(clusters)
    repeated_questions = max(0, total_questions - unique_questions)

    chapter_stats = {}
    repeated_details = []
    for cluster in clusters:
        count = len(cluster["items"])
        ch = cluster["chapter"]
        if ch not in chapter_stats:
            chapter_stats[ch] = {"chapter": ch, "totalQuestions": 0, "repeatedQuestions": 0, "uniqueQuestions": 0}
        chapter_stats[ch]["totalQuestions"] += count
        chapter_stats[ch]["uniqueQuestions"] += 1
        if count > 1:
            # Duplicate instances beyond the canonical question ensure chapter sums match global totals
            chapter_stats[ch]["repeatedQuestions"] += (count - 1)

        if count >= 2:
            repeated_details.append({
                "question": cluster["representative"],
                "chapter": ch,
                "repeatCount": count,
                "locations": [item["location"] for item in cluster["items"]],
                "occurrences": [
                    {
                        "year": item["year"],
                        "paperName": item["paperName"],
                        "questionNo": item["questionNo"],
                        "similarity": item["similarity"]
                    }
                    for item in cluster["items"]
                ]
            })

    repeated_details.sort(key=lambda r: (-r["repeatCount"], r["question"]))
    chapter_rows = sorted(
        chapter_stats.values(),
        key=lambda c: (-c["totalQuestions"], c["chapter"])
    )

    return {
        "reportTitle": "PixieIQ – Detailed PYQ Analysis",
        "mode": "LIVE_ANALYSIS",
        "summary": {
            "totalQuestions": total_questions,
            "repeatedQuestions": repeated_questions,
            "uniqueQuestions": unique_questions,
            "papersAnalysed": papers_analysed,
            "repeatedClusterCount": len(repeated_details)
        },
        "chapterAnalysis": chapter_rows,
        "repeatedDetails": repeated_details
    }
