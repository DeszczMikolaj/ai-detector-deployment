package detector.admin;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Kierunek zależności {@code web → application ← (persistence, aws)} (porty-i-widoki.md, ADR-0011, ADR-0022).
 * Reguły pilnują, żeby panel zależał wyłącznie od portów i rekordów widoków.
 */
@AnalyzeClasses(packages = "detector.admin", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String PORT = "detector.admin.application.port..";
    private static final String VIEW = "detector.admin.application.view..";
    private static final String FAKE = "detector.admin.application.fake..";
    private static final String WEB = "detector.admin.web..";

    @ArchTest
    static final ArchRule portsAreFreeOfWebDataAndAws = noClasses()
            .that().resideInAPackage(PORT)
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web..", "org.springframework.http..", "jakarta.servlet..",
                    "jakarta.persistence..", "org.springframework.data..", "org.hibernate..",
                    "software.amazon.awssdk..", "detector.admin.aws..", WEB, FAKE)
            .because("porty admin-ui opisują przypadki użycia, nie technologię (porty-i-widoki.md)");

    @ArchTest
    static final ArchRule viewsDependOnlyOnJdk = classes()
            .that().resideInAPackage(VIEW)
            .should().onlyDependOnClassesThat().resideInAnyPackage("java..", VIEW)
            .because("rekordy widoków to typy parametrów szablonów JTE — bez frameworków i bez portów");

    @ArchTest
    static final ArchRule viewsAreRecordsOrEnums = classes()
            .that().resideInAPackage(VIEW).and().areTopLevelClasses().and().areNotEnums()
            .should().beAssignableTo(Record.class)
            .because("rekordy widoków są niezmienne (List.copyOf w konstruktorze)");

    @ArchTest
    static final ArchRule webDoesNotTouchPersistenceOrAws = noClasses()
            .that().resideInAPackage(WEB)
            .should().dependOnClassesThat().resideInAnyPackage(
                    "jakarta.persistence..", "org.springframework.data..", "org.hibernate..",
                    "detector.admin.persistence..", "detector.admin.aws..", "software.amazon.awssdk..")
            .orShould().dependOnClassesThat().areAnnotatedWith("jakarta.persistence.Entity")
            .because("admin-ui zależy wyłącznie od portów i rekordów widoków (ADR-0011)");

    @ArchTest
    static final ArchRule applicationDoesNotDependOnWeb = noClasses()
            .that().resideInAPackage("detector.admin.application..")
            .should().dependOnClassesThat().resideInAPackage(WEB)
            .because("kierunek zależności web → application");

    @ArchTest
    static final ArchRule onlyFakesUseFakes = noClasses()
            .that().resideOutsideOfPackage(FAKE)
            .should().dependOnClassesThat().resideInAPackage(FAKE)
            .because("atrapy włącza wyłącznie profil fake, kod produkcyjny ich nie zna");
}
