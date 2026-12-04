package detector.admin.aws;

import detector.admin.application.port.ChampionAliasPort;
import detector.admin.application.port.ChampionPair;
import detector.admin.application.port.ExternalServiceException;
import java.util.Map;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.EnvironmentResponse;
import software.amazon.awssdk.services.lambda.model.GetAliasRequest;
import software.amazon.awssdk.services.lambda.model.GetFunctionRequest;
import software.amazon.awssdk.services.lambda.model.GetFunctionResponse;

/**
 * {@link ChampionAliasPort} na Lambda API: wersja z aliasu, potem obraz i model tej wersji — nigdy z {@code $LATEST}
 * ani ze stanu Terraformu (ADR-0023, pkt 3).
 */
public class LambdaChampionAliasAdapter implements ChampionAliasPort {

    private final LambdaClient lambda;
    private final String function;
    private final String alias;

    public LambdaChampionAliasAdapter(LambdaClient lambda, AwsProperties properties) {
        this.lambda = lambda;
        this.function = properties.inferenceFunction();
        this.alias = properties.inferenceAlias();
    }

    @Override
    public ChampionPair readChampion() {
        try {
            String version = lambda.getAlias(GetAliasRequest.builder().functionName(function).name(alias).build())
                    .functionVersion();
            GetFunctionResponse fn = lambda.getFunction(
                    GetFunctionRequest.builder().functionName(function).qualifier(version).build());
            EnvironmentResponse environment = fn.configuration().environment();
            Map<String, String> variables = environment == null ? Map.of() : environment.variables();
            return new ChampionPair(version, fn.code().imageUri(), variables.get("MODEL_URI"),
                    variables.get("MODEL_SHA256"));
        } catch (SdkException e) {
            throw new ExternalServiceException("Nie udało się odczytać aliasu " + alias + " funkcji " + function + ": "
                    + e.getMessage(), e);
        }
    }
}
