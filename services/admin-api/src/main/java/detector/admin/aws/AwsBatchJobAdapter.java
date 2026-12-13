package detector.admin.aws;

import detector.admin.application.port.BatchJobPort;
import detector.admin.application.port.BatchJobRequest;
import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.JobQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.batch.BatchClient;
import software.amazon.awssdk.services.batch.model.SubmitJobRequest;
import software.amazon.awssdk.services.batch.model.TerminateJobRequest;

/** {@link BatchJobPort} na AWS Batch: kolejki projektu {@code ai-text-detector-spot} i {@code -ondemand}. */
public class AwsBatchJobAdapter implements BatchJobPort {

    private static final Logger log = LoggerFactory.getLogger(AwsBatchJobAdapter.class);

    private final BatchClient batch;
    private final AwsProperties properties;

    public AwsBatchJobAdapter(BatchClient batch, AwsProperties properties) {
        this.batch = batch;
        this.properties = properties;
    }

    @Override
    public String submit(BatchJobRequest request) {
        String queue = queueName(request.queue());
        try {
            String jobId = batch.submitJob(SubmitJobRequest.builder()
                    .jobName(request.jobName())
                    .jobQueue(queue)
                    .jobDefinition(request.jobDefinition())
                    .parameters(request.parameters())
                    .build()).jobId();
            log.atInfo().addKeyValue("event", "batch_job_submitted").addKeyValue("job_id", jobId)
                    .addKeyValue("job_name", request.jobName()).addKeyValue("queue", queue)
                    .log("Zlecono job Batch {} ({})", request.jobName(), jobId);
            return jobId;
        } catch (SdkException e) {
            throw new ExternalServiceException("AWS Batch odrzucił zlecenie joba " + request.jobName() + ": "
                    + e.getMessage(), e);
        }
    }

    @Override
    public void terminate(String jobId, String reason) {
        try {
            batch.terminateJob(TerminateJobRequest.builder().jobId(jobId).reason(reason).build());
            log.atInfo().addKeyValue("event", "batch_job_terminated").addKeyValue("job_id", jobId)
                    .log("Przerwano job Batch {}", jobId);
        } catch (SdkException e) {
            throw new ExternalServiceException("Nie udało się przerwać joba Batch " + jobId + ": " + e.getMessage(), e);
        }
    }

    String queueName(JobQueue queue) {
        return switch (queue) {
            case SPOT -> properties.spotQueue();
            case ONDEMAND -> properties.ondemandQueue();
        };
    }
}
