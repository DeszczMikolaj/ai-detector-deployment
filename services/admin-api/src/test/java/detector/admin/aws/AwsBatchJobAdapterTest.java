package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import detector.admin.application.port.BatchJobRequest;
import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.JobQueue;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.batch.BatchClient;
import software.amazon.awssdk.services.batch.model.SubmitJobRequest;
import software.amazon.awssdk.services.batch.model.SubmitJobResponse;
import software.amazon.awssdk.services.batch.model.TerminateJobRequest;

class AwsBatchJobAdapterTest {

    private final BatchClient batch = mock(BatchClient.class);
    private final AwsBatchJobAdapter adapter = new AwsBatchJobAdapter(batch, AwsTestProperties.PROPERTIES);

    @Test
    void submitsJobToTheMappedQueueWithParameters() {
        when(batch.submitJob(any(SubmitJobRequest.class))).thenReturn(SubmitJobResponse.builder().jobId("job-1").build());

        String jobId = adapter.submit(new BatchJobRequest("run-42-generate", JobQueue.ONDEMAND,
                "ai-text-detector-generate", Map.of("runId", "42")));

        assertThat(jobId).isEqualTo("job-1");
        ArgumentCaptor<SubmitJobRequest> sent = ArgumentCaptor.forClass(SubmitJobRequest.class);
        verify(batch).submitJob(sent.capture());
        assertThat(sent.getValue().jobQueue()).isEqualTo("queue-ondemand");
        assertThat(sent.getValue().jobName()).isEqualTo("run-42-generate");
        assertThat(sent.getValue().jobDefinition()).isEqualTo("ai-text-detector-generate");
        assertThat(sent.getValue().parameters()).containsEntry("runId", "42");
    }

    @Test
    void spotIsTheDefaultQueueName() {
        assertThat(adapter.queueName(JobQueue.SPOT)).isEqualTo("queue-spot");
    }

    @Test
    void wrapsSdkErrorsOnSubmit() {
        when(batch.submitJob(any(SubmitJobRequest.class))).thenThrow(SdkClientException.create("timeout"));

        assertThatThrownBy(() -> adapter.submit(new BatchJobRequest("run-1", JobQueue.SPOT, "def", null)))
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("run-1");
    }

    @Test
    void terminatesJobWithReason() {
        adapter.terminate("job-1", "przerwane przez administratora");

        ArgumentCaptor<TerminateJobRequest> sent = ArgumentCaptor.forClass(TerminateJobRequest.class);
        verify(batch).terminateJob(sent.capture());
        assertThat(sent.getValue().jobId()).isEqualTo("job-1");
        assertThat(sent.getValue().reason()).isEqualTo("przerwane przez administratora");
    }

    @Test
    void wrapsSdkErrorsOnTerminate() {
        when(batch.terminateJob(any(TerminateJobRequest.class))).thenThrow(SdkClientException.create("denied"));

        assertThatThrownBy(() -> adapter.terminate("job-1", "x")).isInstanceOf(ExternalServiceException.class);
    }

    @Test
    void rejectsInvalidJobNames() {
        assertThatThrownBy(() -> new BatchJobRequest("run 42/x", JobQueue.SPOT, "def", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
