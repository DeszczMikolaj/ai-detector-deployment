package detector.admin;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.port.SamplePort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

/** Bez profilu {@code fake} żaden bean z pakietu atrap nie powstaje (realizacje portów dostarczą R03 i P09). */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
class DefaultProfileHasNoFakesTest {

    @Autowired
    ApplicationContext context;

    @Test
    void noFakePortsWithoutProfile() {
        // Realizacje portów z R03/P09 są dozwolone — nie może być tylko atrap.
        assertThat(context.getBeansOfType(SamplePort.class).values())
                .noneMatch(port -> port.getClass().getPackageName().equals("detector.admin.application.fake"));
        assertThat(context.getBeanDefinitionNames())
                .noneMatch(name -> {
                    Class<?> type = context.getType(name);
                    return type != null && type.getPackageName().equals("detector.admin.application.fake");
                });
        assertThat(context.containsBean("fakeAdminState")).isFalse();
    }
}
