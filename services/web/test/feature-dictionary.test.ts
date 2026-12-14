import { describe, expect, it } from "vitest";
import featureSchema from "../../../contracts/features/feature-schema.v2.json";
import { FEATURE_SCHEMA_VERSION, featureDictionaryV2 } from "../src/lib/feature-dictionary.v2.ts";
import type { FeatureEntry } from "../src/lib/feature-dictionary.v2.ts";

// FE-D10: the dictionary covers exactly the features of feature-schema.v2.json, which the
// Python package exports (contracts/tests/test_feature_schema.py keeps it in sync).
const schema = featureSchema as { feature_schema_version: string; features: string[] };
const dictionary: Record<string, FeatureEntry> = featureDictionaryV2;

describe("feature dictionary v2", () => {
  it("matches the schema version", () => {
    expect(schema.feature_schema_version).toBe(FEATURE_SCHEMA_VERSION);
  });

  it("has exactly the 38 features of the schema, no missing and no extra", () => {
    expect(schema.features).toHaveLength(38);
    expect(Object.keys(dictionary).sort()).toEqual([...schema.features].sort());
  });

  it.each(schema.features)("%s has a label, gender, description and format", (name) => {
    const entry = dictionary[name];
    expect(entry?.label.length).toBeGreaterThan(3);
    expect(["m", "f", "n"]).toContain(entry?.gender);
    expect(entry?.description.length).toBeGreaterThan(10);
    expect(["integer", "percent", "number", "chars"]).toContain(entry?.format.kind);
    // Labels start lower-case: the level adjective comes first ("niska zmienność ...").
    expect(entry?.label.charAt(0)).toBe(entry?.label.charAt(0).toLocaleLowerCase("pl-PL"));
  });

  it("gives own level words only as five ordered entries", () => {
    for (const entry of Object.values(dictionary)) {
      if (entry.levels) expect(entry.levels).toHaveLength(5);
    }
    expect(dictionary.Zipf_Slope?.levels?.[0]).toBe("bardzo strome");
  });
});
