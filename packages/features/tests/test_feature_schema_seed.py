"""core.feature_schema w bazie musi mieć te same nazwy cech i tę samą kolejność co FEATURE_NAMES (etap IV, 7.12).

Test czyta migrację z danymi słownikowymi admin-api zamiast łączyć się z bazą: wiersz schematu cech powstaje
wyłącznie w tej migracji, a nowa wersja schematu to nowa migracja z nowym wierszem.
"""

from __future__ import annotations

import re
from pathlib import Path

from detector_features.schema import FEATURE_NAMES, FEATURE_SCHEMA_VERSION

MIGRATIONS = Path(__file__).resolve().parents[3] / "services" / "admin-api" / "src" / "main" / "resources" / "db" / "migration"


def _seeded_schemas() -> dict[str, list[str]]:
    """Wersja schematu → nazwy cech ze wszystkich INSERT INTO core.feature_schema w migracjach."""
    pattern = re.compile(
        r"INSERT INTO core\.feature_schema\s*\([^)]*\)\s*VALUES\s*\(\s*'(?P<version>[^']+)'\s*,\s*ARRAY\[(?P<names>[^\]]*)\]",
        re.IGNORECASE,
    )
    seeded: dict[str, list[str]] = {}
    for path in sorted(MIGRATIONS.glob("V*__*.sql")):
        for match in pattern.finditer(path.read_text(encoding="utf-8")):
            seeded[match["version"]] = re.findall(r"'([^']+)'", match["names"])
    return seeded


def test_current_feature_schema_is_seeded_in_database() -> None:
    seeded = _seeded_schemas()
    assert FEATURE_SCHEMA_VERSION in seeded, (
        f"Brak wiersza core.feature_schema dla wersji {FEATURE_SCHEMA_VERSION}: dodaj migrację admin-api."
    )
    assert seeded[FEATURE_SCHEMA_VERSION] == list(FEATURE_NAMES), "nazwy i kolejność cech muszą być identyczne"
