package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import detector.admin.application.port.ExternalServiceException;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.Ec2Exception;
import software.amazon.awssdk.services.ec2.model.StopInstancesRequest;

class Ec2InstanceControlAdapterTest {

    private final Ec2Client ec2 = mock(Ec2Client.class);

    @Test
    void stopsOnlyItsOwnInstance() {
        new Ec2InstanceControlAdapter(ec2, AwsTestProperties.PROPERTIES).stopSelf();

        ArgumentCaptor<StopInstancesRequest> request = ArgumentCaptor.forClass(StopInstancesRequest.class);
        verify(ec2).stopInstances(request.capture());
        assertThat(request.getValue().instanceIds()).containsExactly("i-0123456789abcdef0");
    }

    @Test
    void awsErrorBecomesExternalServiceException() {
        when(ec2.stopInstances(any(StopInstancesRequest.class)))
                .thenThrow(Ec2Exception.builder().message("UnauthorizedOperation").build());

        assertThatThrownBy(() -> new Ec2InstanceControlAdapter(ec2, AwsTestProperties.PROPERTIES).stopSelf())
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("UnauthorizedOperation");
    }

    @Test
    void missingInstanceIdIsAnErrorWithoutCallingAws() {
        AwsProperties withoutId = new AwsProperties(true, "eu-north-1", "b", "f", "champion", "s", "o",
                Duration.ofSeconds(5), Duration.ofSeconds(10), " ");

        assertThatThrownBy(() -> new Ec2InstanceControlAdapter(ec2, withoutId).stopSelf())
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("instance-id");
        verifyNoInteractions(ec2);
    }
}
