package detector.admin.application.port;

import detector.admin.application.view.CalibrationBin;
import detector.admin.application.view.ConfusionMatrix;
import detector.admin.application.view.GlobalImportance;
import java.util.List;
import java.util.Optional;

/**
 * Sekcje raportu ewaluacji, których nie ma w bazie: krzywe kalibracji, macierze pomyłek i globalna ważność cech
 * (S8, review #105 pkt 3). Źródło: niezmienny raport {@code evaluation-report.v1} w S3. W bazie zostaje tylko to, po
 * czym panel filtruje i sortuje (bramki, metryki).
 */
public interface EvaluationReportPort {

    /**
     * Sekcje ostatniego raportu, w którym model o tej wersji był challengerem. Pusto, gdy raportu nie ma albo nie da
     * się go odczytać — widok pokazuje wtedy resztę raportu z bazy, a nie błąd.
     */
    Optional<ReportDetails> details(String modelVersion);

    /** Kalibracja championa jest pusta przy imporcie bez championa (v1.1, U-26). */
    record ReportDetails(List<CalibrationBin> calibrationChampion, List<CalibrationBin> calibrationChallenger,
                         List<ConfusionMatrix> confusion, List<GlobalImportance> importance) {

        public ReportDetails {
            calibrationChampion = List.copyOf(calibrationChampion);
            calibrationChallenger = List.copyOf(calibrationChallenger);
            confusion = List.copyOf(confusion);
            importance = List.copyOf(importance);
        }
    }
}
