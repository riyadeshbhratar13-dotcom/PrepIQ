-- =========================================
-- ExamIQ Sample Data (MySQL)
-- =========================================

USE examiq_db;

-- -----------------------------------------------------
-- Sample Exams
-- -----------------------------------------------------
INSERT IGNORE INTO exams (id, name, description, category, chapter_count) VALUES
(1, 'JEE Main', 'Joint Entrance Examination for engineering admissions', 'engineering', 25),
(2, 'NEET', 'National Eligibility cum Entrance Test for medical admissions', 'medical', 22),
(3, 'SSC CGL', 'Staff Selection Commission Combined Graduate Level', 'government', 18),
(4, 'UPSC Prelims', 'Union Public Service Commission Civil Services', 'government', 30),
(5, 'MPSC', 'Maharashtra Public Service Commission', 'government', 24),
(6, 'SSC CHSL', 'Staff Selection Commission Combined Higher Secondary', 'government', 18),
(7, 'Banking Exams', 'IBPS PO/Clerk and SBI Banking Examinations', 'government', 20),
(8, 'Railway Exams', 'RRB NTPC and Group D Examinations', 'government', 20),
(9, 'NDA', 'National Defence Academy Written Examination', 'government', 22),
(10, 'CDS', 'Combined Defence Services Examination', 'government', 20),
(11, 'JEE Advanced', 'Joint Entrance Examination (Advanced)', 'engineering', 28),
(12, 'MHT CET', 'Maharashtra Common Entrance Test (PCM / PCB)', 'engineering', 24),
(13, 'CUET', 'Common University Entrance Test', 'general', 20),
(14, 'GATE', 'Graduate Aptitude Test in Engineering', 'engineering', 25),
(15, 'CAT', 'Common Admission Test (MBA)', 'management', 18);

-- -----------------------------------------------------
-- Sample Questions for JEE Main (exam_id = 1)
-- -----------------------------------------------------
INSERT IGNORE INTO questions (id, exam_id, question_text, option_a, option_b, option_c, option_d, correct_answer, topic, difficulty) VALUES
(1, 1, 'What is the derivative of x^2 with respect to x?', 'x', '2x', '2x^2', 'x^2', 1, 'Mathematics - Calculus', 'EASY'),
(2, 1, 'Which of the following is a scalar quantity?', 'Force', 'Velocity', 'Mass', 'Acceleration', 2, 'Physics - Mechanics', 'EASY'),
(3, 1, 'The atomic number of Carbon is?', '4', '6', '8', '12', 1, 'Chemistry - Inorganic', 'EASY'),
(4, 1, 'Solve: 2x + 5 = 15', 'x = 3', 'x = 5', 'x = 7', 'x = 10', 1, 'Mathematics - Algebra', 'EASY'),
(5, 1, 'Unit of force in SI system is?', 'Newton', 'Joule', 'Watt', 'Pascal', 0, 'Physics - Mechanics', 'EASY'),
(6, 1, 'What is the integral of 1/x dx?', 'ln|x| + C', '1/x^2 + C', 'x + C', 'e^x + C', 0, 'Mathematics - Calculus', 'MEDIUM'),
(7, 1, 'Which gas is known as laughing gas?', 'CO2', 'N2O', 'NO2', 'SO2', 1, 'Chemistry - Inorganic', 'MEDIUM'),
(8, 1, 'Ohm\'s law states V = ?', 'IR', 'I/R', 'R/I', 'I + R', 0, 'Physics - Electrodynamics', 'MEDIUM'),
(9, 1, 'The pH of pure water at 25°C is?', '0', '7', '14', '1', 1, 'Chemistry - Physical', 'MEDIUM'),
(10, 1, 'Projectile motion path is?', 'Linear', 'Circular', 'Parabolic', 'Elliptical', 2, 'Physics - Mechanics', 'MEDIUM'),
(11, 1, 'Find the roots of x^2 - 5x + 6 = 0', 'x = 1, 6', 'x = 2, 3', 'x = -2, -3', 'x = 5, 6', 1, 'Mathematics - Algebra', 'MEDIUM'),
(12, 1, 'Which enzyme digests proteins?', 'Amylase', 'Lipase', 'Pepsin', 'Sucrase', 2, 'Biology - Digestion', 'MEDIUM'),
(13, 1, 'The speed of light in vacuum is?', '3 x 10^8 m/s', '3 x 10^6 m/s', '3 x 10^10 m/s', '3 x 10^4 m/s', 0, 'Physics - Optics', 'HARD'),
(14, 1, 'Quantum number that describes orbital shape is?', 'n', 'l', 'm', 's', 1, 'Physics - Modern Physics', 'HARD'),
(15, 1, 'IUPAC name of CH3COOH is?', 'Methanol', 'Ethanol', 'Acetic Acid', 'Formic Acid', 2, 'Chemistry - Organic', 'HARD'),
(16, 1, 'Eigenvalues of a 2x2 identity matrix are?', '0, 0', '1, 1', '1, 0', '2, 2', 1, 'Mathematics - Algebra', 'HARD'),
(17, 1, 'Second law of thermodynamics deals with?', 'Energy conservation', 'Entropy', 'Temperature', 'Pressure', 1, 'Physics - Modern Physics', 'HARD'),
(18, 1, 'Photosynthesis occurs in?', 'Mitochondria', 'Chloroplast', 'Ribosome', 'Nucleus', 1, 'Biology - Cell Biology', 'HARD'),
(19, 1, 'Capital of France is?', 'London', 'Berlin', 'Paris', 'Madrid', 2, 'General Knowledge', 'EASY'),
(20, 1, 'Who wrote Romeo and Juliet?', 'Charles Dickens', 'William Shakespeare', 'Jane Austen', 'Mark Twain', 1, 'General Knowledge', 'EASY'),

-- -----------------------------------------------------
-- Sample Questions for NEET (exam_id = 2)
-- -----------------------------------------------------
(21, 2, 'Which organelle is known as the powerhouse of the cell?', 'Nucleus', 'Mitochondria', 'Golgi body', 'Lysosome', 1, 'Biology - Cell Biology', 'EASY'),
(22, 2, 'DNA replication takes place in which phase of the cell cycle?', 'G1 phase', 'S phase', 'G2 phase', 'M phase', 1, 'Biology - Genetics', 'MEDIUM'),
(23, 2, 'Which vitamin is essential for blood clotting?', 'Vitamin A', 'Vitamin C', 'Vitamin D', 'Vitamin K', 3, 'Biology - Human Physiology', 'EASY'),
(24, 2, 'Which bond joins amino acids in a protein?', 'Glycosidic bond', 'Peptide bond', 'Hydrogen bond', 'Ester bond', 1, 'Chemistry - Biomolecules', 'MEDIUM'),
(25, 2, 'What is the SI unit of electric charge?', 'Ampere', 'Volt', 'Coulomb', 'Ohm', 2, 'Physics - Electrodynamics', 'EASY'),

-- -----------------------------------------------------
-- Sample Questions for SSC CGL (exam_id = 3)
-- -----------------------------------------------------
(26, 3, 'If a train runs at 72 km/h, what is its speed in m/s?', '15 m/s', '20 m/s', '25 m/s', '30 m/s', 1, 'Quantitative Aptitude', 'EASY'),
(27, 3, 'Find the missing number in the series: 2, 6, 12, 20, 30, ?', '36', '40', '42', '44', 2, 'Reasoning', 'MEDIUM'),
(28, 3, 'Choose the correct synonym of "ABUNDANT":', 'Scarce', 'Plentiful', 'Fragile', 'Brief', 1, 'English Comprehension', 'EASY'),
(29, 3, 'Which Article of the Indian Constitution deals with Equality before Law?', 'Article 14', 'Article 19', 'Article 21', 'Article 32', 0, 'General Awareness', 'MEDIUM'),
(30, 3, 'The simple interest on Rs. 1000 at 10% per annum for 2 years is:', 'Rs. 100', 'Rs. 150', 'Rs. 200', 'Rs. 250', 2, 'Quantitative Aptitude', 'EASY'),

-- -----------------------------------------------------
-- Sample Questions for UPSC Prelims (exam_id = 4)
-- -----------------------------------------------------
(31, 4, 'Which river is known as the "Sorrow of Bihar"?', 'Ganga', 'Kosi', 'Damodar', 'Brahmaputra', 1, 'Geography', 'EASY'),
(32, 4, 'Who presided over the Lahore Session of the Indian National Congress in 1929?', 'Mahatma Gandhi', 'Jawaharlal Nehru', 'Subhas Chandra Bose', 'Sardar Patel', 1, 'History', 'MEDIUM'),
(33, 4, 'Which schedule of the Indian Constitution contains the Anti-Defection Law?', 'Eighth Schedule', 'Ninth Schedule', 'Tenth Schedule', 'Eleventh Schedule', 2, 'Polity', 'MEDIUM'),
(34, 4, 'Repo rate is the rate at which:', 'Banks lend to customers', 'RBI lends short-term funds to commercial banks', 'Government borrows from public', 'Banks deposit surplus with RBI', 1, 'Economy', 'MEDIUM'),
(35, 4, 'Which gas contributes most to the greenhouse effect on Earth?', 'Methane', 'Carbon dioxide', 'Water vapour', 'Nitrous oxide', 2, 'Environment', 'HARD');
