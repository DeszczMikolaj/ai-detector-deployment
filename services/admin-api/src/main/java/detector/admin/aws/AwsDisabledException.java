package detector.admin.aws;

import detector.admin.application.port.ExternalServiceException;

/** Zgłaszany przez adaptery „AWS wyłączone”, gdy {@code detector.aws.enabled=false}. */
public class AwsDisabledException extends ExternalServiceException {

    public AwsDisabledException() {
        super("Integracja z AWS wyłączona (detector.aws.enabled=false)");
    }
}
