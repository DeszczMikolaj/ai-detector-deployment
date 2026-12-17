package detector.admin.aws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import detector.admin.application.port.InferenceReleasePort.SmokeTestFailedException;
import detector.admin.aws.LambdaSmokeTest.Document;
import detector.admin.aws.LambdaSmokeTest.Evaluation;
import detector.admin.aws.LambdaSmokeTest.Explanation;
import detector.admin.aws.LambdaSmokeTest.Model;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;
import software.amazon.awssdk.services.lambda.model.InvokeResponse;
import tools.jackson.databind.json.JsonMapper;

class LambdaSmokeTestTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, Object> GOOD = Map.of("schema_version", "1.1", "model", Map.of("version", "v2"),
            "document", Map.of("category", "human_style", "ai_probability", 0.15),
            "explanation", Map.of("top_features", List.of(1, 2, 3, 4, 5)), "timing", Map.of());

    private final LambdaClient lambda = mock(LambdaClient.class);
    private final Sleeper sleeper = mock(Sleeper.class);
    private final LambdaSmokeTest smokeTest = new LambdaSmokeTest(lambda, "inference-fn", Duration.ofSeconds(10), 3,
            Duration.ofMillis(1), sleeper);

    @Test
    void passesForAHealthyVersion() {
        respond(text -> text.isBlank() ? http(400, Map.of("error", "empty")) : http(200, GOOD));

        smokeTest.run("9", "v2");

        ArgumentCaptor<InvokeRequest> requests = ArgumentCaptor.forClass(InvokeRequest.class);
        verify(lambda, times(1 + LambdaSmokeTest.EVALUATIONS + 1)).invoke(requests.capture());
        assertThat(requests.getValue().qualifier()).isEqualTo("9");
        assertThat(requests.getValue().functionName()).isEqualTo("inference-fn");
    }

    @Test
    void retriesWarmUpUntilTheVersionResponds() {
        when(lambda.invoke(any(InvokeRequest.class)))
                .thenThrow(SdkClientException.create("Read timed out"))
                .thenReturn(response(http(200, GOOD)), response(http(200, GOOD)), response(http(200, GOOD)),
                        response(http(200, GOOD)), response(http(400, Map.of())));

        smokeTest.run("9", "v2");

        verify(sleeper).sleep(Duration.ofMillis(1));
    }

    @Test
    void failsWhenWarmUpIsExhausted() {
        when(lambda.invoke(any(InvokeRequest.class)))
                .thenReturn(InvokeResponse.builder().functionError("Unhandled")
                        .payload(SdkBytes.fromUtf8String("{\"errorMessage\":\"init\"}")).build());

        assertThatThrownBy(() -> smokeTest.run("9", "v2"))
                .isInstanceOf(SmokeTestFailedException.class)
                .hasMessageContaining("3 próbach");
        verify(sleeper, times(2)).sleep(Duration.ofMillis(1));
    }

    @Test
    void failsOnUnexpectedModelVersion() {
        respond(text -> text.isBlank() ? http(400, Map.of()) : http(200, GOOD));

        assertThatThrownBy(() -> smokeTest.run("9", "v3"))
                .isInstanceOf(SmokeTestFailedException.class)
                .hasMessageContaining("model.version=v2, oczekiwano v3");
    }

    @Test
    void failsWhenEmptyTextIsNotRejected() {
        respond(text -> http(200, GOOD));

        assertThatThrownBy(() -> smokeTest.run("9", "v2"))
                .isInstanceOf(SmokeTestFailedException.class)
                .hasMessageContaining("pusty tekst");
    }

    @Test
    void failsOnMalformedResponse() {
        when(lambda.invoke(any(InvokeRequest.class))).thenReturn(response(http(200, GOOD)))
                .thenReturn(InvokeResponse.builder().payload(SdkBytes.fromUtf8String("not json")).build());

        assertThatThrownBy(() -> smokeTest.run("9", "v2")).isInstanceOf(SmokeTestFailedException.class);
    }

    @Test
    void checkReportsEveryContractViolation() {
        assertThat(LambdaSmokeTest.check(null, "v2")).containsExactly("odpowiedź bez treści");
        assertThat(LambdaSmokeTest.check(new Evaluation("2.0", new Model("v1"), new Document("maybe", 1.5),
                new Explanation(List.of(1))), "v2")).hasSize(5);
        assertThat(LambdaSmokeTest.check(new Evaluation("1.1", null, null, null), null)).hasSize(3);
        assertThat(LambdaSmokeTest.check(new Evaluation("1.1", new Model("x"), new Document("ai_style", 0.9),
                new Explanation(List.of(1, 2, 3, 4, 5))), null)).isEmpty();
    }

    private void respond(Function<String, String> byText) {
        when(lambda.invoke(any(InvokeRequest.class))).thenAnswer(invocation -> {
            InvokeRequest request = invocation.getArgument(0);
            Map<?, ?> event = JSON.readValue(request.payload().asUtf8String(), Map.class);
            Map<?, ?> body = JSON.readValue((String) event.get("body"), Map.class);
            return response(byText.apply((String) body.get("text")));
        });
    }

    private static InvokeResponse response(String payload) {
        return InvokeResponse.builder().statusCode(200).payload(SdkBytes.fromUtf8String(payload)).build();
    }

    private static String http(int status, Map<String, Object> body) {
        return JSON.writeValueAsString(Map.of("statusCode", status, "body", JSON.writeValueAsString(body)));
    }
}
