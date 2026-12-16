package detector.admin.application.view;

/** Cecha poza rozkładem treningowym i liczba żądań, w których wystąpiła. */
public record FeatureCount(String feature, String labelPl, long count) {
}
