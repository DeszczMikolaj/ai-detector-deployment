package detector.admin.aws;

import java.time.Duration;

final class AwsTestProperties {

    static final AwsProperties PROPERTIES = new AwsProperties(true, "eu-north-1", "artifacts-bucket",
            "inference-fn", "champion", "queue-spot", "queue-ondemand", Duration.ofSeconds(5), Duration.ofSeconds(10));

    private AwsTestProperties() {
    }
}
