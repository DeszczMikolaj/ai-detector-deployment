package detector.admin.application.view;

import java.util.List;

/** Skład zbioru treningowego challengera. */
public record DatasetSummary(int samplesTotal, int samplesHuman, int samplesAi, List<GeneratorShare> generators,
                             String testSet, int testSetSize, String manifestUri) {

    public DatasetSummary {
        generators = List.copyOf(generators);
    }
}
