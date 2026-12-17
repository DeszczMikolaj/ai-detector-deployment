-- V8: dane słownikowe — schemat cech v2, domeny i ustawienia domyślne (etap IV, podrozdz. 7.9).
-- Zmiana wartości po wdrożeniu: nowa migracja albo panel (ustawienia), nigdy edycja tego pliku.

-- Schemat cech v2: nazwy w kolejności FEATURE_NAMES z packages/features/src/detector_features/schema.py.
-- Zgodność pilnuje test packages/features/tests/test_feature_schema_seed.py (etap IV, podrozdz. 7.12).
INSERT INTO core.feature_schema (version, feature_names, feature_count, spacy_model)
VALUES ('2', ARRAY[
        'Token_Count', 'Char_Length', 'Comma_Ratio', 'Dot_Ratio',
        'Avg_Sent_Len', 'Var_Sent_Len', 'TTR', 'HLR',
        'Entropy', 'Avg_Word_Len', 'Var_Word_Len', 'Yules_K',
        'MTLD', 'Noun_Ratio', 'Verb_Ratio', 'Adj_Ratio',
        'Avg_Dep_Depth', 'Max_Dep_Depth', 'Zipf_MAPE', 'Zipf_Correlation',
        'Zipf_Slope', 'Zipf_Residual_Var', 'Zipf_KS_Stat', 'Metric_R',
        'Taylor_b', 'RQA_Recurrence_Rate', 'RQA_Determinism', 'RQA_Entropy',
        'RQA_Laminarity', 'CRQA_Recurrence_Rate', 'CRQA_Determinism', 'CRQA_Entropy',
        'CRQA_Laminarity', 'NVG_Avg_Degree', 'NVG_Clustering', 'NVG_Avg_Path_Length',
        'NVG_Graph_Entropy', 'MSE_Entropy_Variance'
    ]::text[], 38, 'pl_core_news_md');

-- TYMCZASOWA lista domen. Żaden dokument projektu nie ustala jeszcze kodów domen, a korpus bazowy nie ma
-- etykiet domen (U-13). Gdy zespół ustali listę, zmieniamy ją nową migracją: nowe kody INSERT, zbędne
-- active = false (kodów nie usuwamy, bo mogą na nie wskazywać próbki).
INSERT INTO core.domain (code, label_pl) VALUES
    ('publicystyka', 'Publicystyka'),
    ('literatura',   'Literatura'),
    ('nauka',        'Tekst naukowy i popularnonaukowy'),
    ('blog',         'Blog'),
    ('forum',        'Forum internetowe'),
    ('urzedowy',     'Tekst urzędowy');

-- Ustawienia domyślne. Wartości z decyzji etapu IV i ADR; zmiana przez panel trafia do audytu.
INSERT INTO core.app_setting (key, value, description) VALUES
    ('retrain.min_new_samples',     '50',    'Próg N_min nowych zweryfikowanych próbek ludzkich do ręcznego uruchomienia douczania (U-01, ADR-0018)'),
    ('validate.token_min',          '300',   'Dolna granica liczby tokenów próbki (WF-A-06, U-33)'),
    ('validate.token_max',          '800',   'Górna granica liczby tokenów próbki (WF-A-06, U-33)'),
    ('generate.chunk_size',         '25',    'Liczba próbek ludzkich w porcji etapu GENERATE (tab. 25)'),
    ('generate.min_success_ratio',  '0.9',   'Minimalny odsetek próbek ludzkich z tekstem AI, przy którym GENERATE kończy się sukcesem (WF-P-07)'),
    ('generate.max_attempts',       '3',     'Liczba prób wygenerowania tekstu AI dla jednej próbki (WF-P-05)'),
    ('extract.chunk_size',          '200',   'Liczba próbek w porcji etapu EXTRACT (tab. 25)'),
    ('pool.max_samples',            '20000', 'Limit P_max liczby próbek w puli treningowej (ADR-0019, U-14)'),
    ('pool.origin_cap_pct',         '50',    'Maksymalny udział jednego pochodzenia w klasie AI, w procentach (ADR-0019, U-14)'),
    ('pool.excluded_origins',       '[]',    'Pochodzenia wycofane z puli decyzją administratora (ADR-0019, pkt 9)'),
    ('eval.max_fpr_threshold',      '0.04',  'FPR na zbiorze validation, przy którym wyznaczamy próg ai_min (ADR-0021, U-04)'),
    ('eval.bootstrap_iterations',   '2000',  'Liczba losowań sparowanego bootstrapu grupowego (ADR-0021)'),
    ('eval.ci_level',               '0.95',  'Poziom przedziału ufności różnicy champion–challenger (ADR-0021)'),
    ('gate.g1_min_delta_pp',        '1.0',   'G1: minimalna poprawa metryki głównej w punktach procentowych (ADR-0021, U-03)'),
    ('gate.g2_max_fpr',             '0.05',  'G2: maksymalny FPR challengera przy ai_min na zbiorze testowym (WF-M-03)'),
    ('gate.g3_min_slice_n',         '100',   'G3: minimalna liczność wycinka domeny albo generatora (WF-M-03)'),
    ('gate.g3_max_drop_pp',         '2.0',   'G3: maksymalne pogorszenie w wycinku w punktach procentowych (WF-M-03)'),
    ('gate.g4_max_ece',             '0.05',  'G4: maksymalny ECE challengera (U-19, U-26)'),
    ('gate.g5_max_slowdown_pct',    '20',    'G5: maksymalne spowolnienie testu kontrolnego w procentach (WF-M-03)'),
    ('timeout.validate_minutes',    '20',    'Limit czasu etapu VALIDATE (tab. 25, U-12)'),
    ('timeout.generate_chunk_minutes', '120', 'Limit czasu porcji GENERATE (tab. 25, U-12)'),
    ('timeout.extract_chunk_minutes',  '60',  'Limit czasu porcji EXTRACT (tab. 25, U-12)'),
    ('timeout.train_minutes',       '120',   'Limit czasu etapu TRAIN (WF-P-13, U-12)'),
    ('timeout.evaluate_minutes',    '15',    'Limit czasu etapu EVALUATE (WF-P-13, U-12)'),
    ('timeout.run_hours',           '8',     'Limit czasu całego uruchomienia; czas zatrzymania EC2 się nie liczy (WN-08, U-29)'),
    ('batch.runnable_max_minutes',  '15',    'Job dłużej w stanie RUNNABLE jest anulowany (WF-P-12)'),
    ('retention.inference_log_days', '90',   'Retencja logu ocen: usuwanie całych partycji (ADR-0006, D6)'),
    ('retention.job_event_days',    '30',    'Retencja zdarzeń ml.job_event (rys. 18)');
