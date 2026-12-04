package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import detector.admin.application.port.ChampionPair;
import detector.admin.application.port.ExternalServiceException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.EnvironmentResponse;
import software.amazon.awssdk.services.lambda.model.FunctionCodeLocation;
import software.amazon.awssdk.services.lambda.model.FunctionConfiguration;
import software.amazon.awssdk.services.lambda.model.GetAliasRequest;
import software.amazon.awssdk.services.lambda.model.GetAliasResponse;
import software.amazon.awssdk.services.lambda.model.GetFunctionRequest;
import software.amazon.awssdk.services.lambda.model.GetFunctionResponse;

class LambdaChampionAliasAdapterTest {

    private final LambdaClient lambda = mock(LambdaClient.class);
    private final LambdaChampionAliasAdapter adapter = new LambdaChampionAliasAdapter(lambda, AwsTestProperties.PROPERTIES);

    @Test
    void readsImageAndModelOfTheVersionBehindTheAlias() {
        when(lambda.getAlias(any(GetAliasRequest.class))).thenReturn(GetAliasResponse.builder().functionVersion("8").build());
        when(lambda.getFunction(any(GetFunctionRequest.class))).thenReturn(function(
                EnvironmentResponse.builder().variables(Map.of("MODEL_URI", "s3://b/models/v1/", "MODEL_SHA256", "abc"))
                        .build()));

        ChampionPair pair = adapter.readChampion();

        assertThat(pair).isEqualTo(new ChampionPair("8", "repo:7c515ae", "s3://b/models/v1/", "abc"));
        ArgumentCaptor<GetFunctionRequest> request = ArgumentCaptor.forClass(GetFunctionRequest.class);
        verify(lambda).getFunction(request.capture());
        assertThat(request.getValue().functionName()).isEqualTo("inference-fn");
        assertThat(request.getValue().qualifier()).isEqualTo("8");
    }

    @Test
    void versionWithoutEnvironmentHasNoModel() {
        when(lambda.getAlias(any(GetAliasRequest.class))).thenReturn(GetAliasResponse.builder().functionVersion("3").build());
        when(lambda.getFunction(any(GetFunctionRequest.class))).thenReturn(function(null));

        ChampionPair pair = adapter.readChampion();

        assertThat(pair.modelUri()).isNull();
        assertThat(pair.modelSha256()).isNull();
    }

    @Test
    void wrapsSdkErrors() {
        when(lambda.getAlias(any(GetAliasRequest.class))).thenThrow(SdkClientException.create("no credentials"));

        assertThatThrownBy(adapter::readChampion)
                .isInstanceOf(ExternalServiceException.class)
                .hasMessageContaining("champion");
    }

    private static GetFunctionResponse function(EnvironmentResponse environment) {
        return GetFunctionResponse.builder()
                .configuration(FunctionConfiguration.builder().environment(environment).build())
                .code(FunctionCodeLocation.builder().imageUri("repo:7c515ae").build())
                .build();
    }
}
