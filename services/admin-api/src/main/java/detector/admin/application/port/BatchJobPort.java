package detector.admin.application.port;

/** Zlecanie i przerywanie jobów pipeline'u douczania w AWS Batch (ADR-0003, ADR-0010). */
public interface BatchJobPort {

    /**
     * Zleca job.
     *
     * @return identyfikator joba nadany przez AWS Batch
     * @throws ExternalServiceException gdy AWS odrzuci zlecenie albo jest niedostępny
     */
    String submit(BatchJobRequest request);

    /**
     * Przerywa job (także oczekujący w kolejce).
     *
     * @param reason powód widoczny w AWS Batch, np. „przerwane przez administratora”
     */
    void terminate(String jobId, String reason);
}
