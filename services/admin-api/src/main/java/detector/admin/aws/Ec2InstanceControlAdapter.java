package detector.admin.aws;

import detector.admin.application.port.ExternalServiceException;
import detector.admin.application.port.InstanceControlPort;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.StopInstancesRequest;

/**
 * {@link InstanceControlPort} na EC2 API. Identyfikator własnej instancji podaje host ({@code prepare.sh} z IMDS →
 * {@code DETECTOR_AWS_INSTANCE_ID}); rola instancji ma {@code ec2:StopInstances} tylko na tę instancję.
 */
public class Ec2InstanceControlAdapter implements InstanceControlPort {

    private final Ec2Client ec2;
    private final String instanceId;

    public Ec2InstanceControlAdapter(Ec2Client ec2, AwsProperties properties) {
        this.ec2 = ec2;
        this.instanceId = properties.instanceId();
    }

    @Override
    public void stopSelf() {
        if (instanceId == null || instanceId.isBlank()) {
            throw new ExternalServiceException("Brak identyfikatora instancji (detector.aws.instance-id)");
        }
        try {
            ec2.stopInstances(StopInstancesRequest.builder().instanceIds(instanceId).build());
        } catch (SdkException e) {
            throw new ExternalServiceException("Nie udało się zatrzymać instancji " + instanceId + ": "
                    + e.getMessage(), e);
        }
    }
}
