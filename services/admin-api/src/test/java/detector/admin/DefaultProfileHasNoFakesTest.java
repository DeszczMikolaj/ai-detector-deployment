package detector.admin;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.SamplePort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

/** Bez profilu {@code fake} atrapy nie powstają (realizacje portów dostarczą R03 i P09). */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class DefaultProfileHasNoFakesTest {

    @Autowired
    ApplicationContext context;

    @Test
    void noFakePortsWithoutProfile() {
        assertThat(context.getBeanNamesForType(SamplePort.class)).isEmpty();
        assertThat(context.containsBean("fakeAdminState")).isFalse();
    }
}
