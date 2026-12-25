"""Execute the actual Room DAO query strings on SQLite; no Android runtime needed."""
import json
from pathlib import Path
import re
import sqlite3
import unittest


DAO_ROOT = Path(__file__).resolve().parents[1] / "app/src/main/java/salve/data/db"


def tag_list(raw):
    """Reference oracle for exact JSON strings, not a substitute for Java wrapper tests."""
    if raw is None:
        return []
    def utf16_length(value):
        return len(value.encode("utf-16-le", errors="surrogatepass")) // 2
    if not isinstance(raw, str) or utf16_length(raw) > 8192:
        return None
    try:
        tags = json.loads(raw)
        if not isinstance(tags, list) or not all(isinstance(t, str) and utf16_length(t) <= 120 for t in tags):
            return None
        unique = list(dict.fromkeys(tags))
        return unique if len(unique) <= 128 else None
    except (TypeError, ValueError, UnicodeError):
        return None


def query(dao, method):
    source = (DAO_ROOT / (dao + ".java")).read_text(encoding="utf-8")
    expression = r'@Query\("((?:\\.|[^"\\])*)"\)\s+[\w<>]+\s+' + re.escape(method) + r'\('
    match = re.search(expression, source)
    if not match:
        raise AssertionError("Missing actual DAO query: " + dao + "." + method)
    return json.loads('"' + match.group(1) + '"')


class MemoryQuerySqlTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.db.executescript("""
            CREATE TABLE recuerdos(id INTEGER PRIMARY KEY, frase TEXT, etiquetas TEXT, timestamp INTEGER);
            CREATE TABLE knowledge_nodes(id INTEGER PRIMARY KEY, etiqueta TEXT, resumen TEXT,
                etiquetasSerializadas TEXT, relevanciaCreativa INTEGER, creadoEn INTEGER);
            CREATE TABLE knowledge_relations(id INTEGER PRIMARY KEY, origenId INTEGER, destinoId INTEGER,
                peso REAL, creadoEn INTEGER);
        """)

    def tearDown(self):
        self.db.close()

    def records(self, *rows):
        self.db.executemany("INSERT INTO recuerdos VALUES (?, ?, ?, ?)", rows)

    def test_chronology_and_recent_search_use_timestamp_then_id(self):
        self.records((9, "proyecto último", "[]", 3000), (2, "proyecto primero", "[]", 1000),
                     (1, "proyecto intermedio", "[]", 2000), (3, "proyecto empate", "[]", 1000))
        self.assertEqual(2, self.db.execute(query("RecuerdoDao", "primerRecuerdo")).fetchone()[0])
        self.assertEqual(9, self.db.execute(query("RecuerdoDao", "ultimoRecuerdo")).fetchone()[0])
        rows = self.db.execute(query("RecuerdoDao", "buscarRecientes"),
                               {"palabraClave": "proyecto", "limite": 3}).fetchall()
        self.assertEqual([9, 1, 3], [row[0] for row in rows])

    def exact_tag_rows(self, tag):
        # Execute the real paging SQL against SQLite; the final selection is now Java
        # (StoredMemoryTags), separately exercised by StorageAudit07Test in Room.
        rows = []
        after = 0
        while True:
            page = self.db.execute(query("RecuerdoDao", "tagCandidates"),
                                   {"encodedTag": json.dumps(tag, ensure_ascii=False), "afterId": after}).fetchall()
            if not page:
                return rows
            rows.extend(r for r in page if tag in (tag_list(r[2]) or []))
            after = page[-1][0]

    def test_profile_lookup_has_exact_literal_tag_and_latest_version(self):
        self.records((1, "antes", '["profile:preference_cafe"]', 1000),
                     (2, "vigente", '["hecho_usuario","profile:preference_cafe"]', 2000),
                     (3, "prefijo", '["profile:preference_cafeteria"]', 4000),
                     (4, "comodín", '["profile:preferenceXcafe"]', 5000),
                     (5, "literal escapado", r'["profile:preference_\u0063afe"]', 3000),
                     (6, "metadatos rotos", '["profile:preference_cafe",', 6000))
        rows = self.exact_tag_rows("profile:preference_cafe")
        self.assertEqual([1, 2, 5], [row[0] for row in rows])
        row = max(rows, key=lambda row: (row[3], row[0]))
        self.assertEqual((5, "literal escapado"), row[:2])

    def test_delete_does_not_remove_prefix_or_underscore_neighbours(self):
        self.records((1, "café", '["profile:preference_cafe"]', 1000),
                     (2, "cafetería", '["profile:preference_cafeteria"]', 2000),
                     (3, "distinto", '["profile:preferenceXcafe"]', 3000),
                     (4, "literal escapado", r'["profile:preference_\u0063afe"]', 4000),
                     (5, "cita", r'["dijo \"profile:preference_cafe\""]', 5000))
        for row in self.exact_tag_rows("profile:preference_cafe"):
            self.db.execute(query("RecuerdoDao", "eliminarId"), {"id": row[0]})
        self.assertEqual([2, 3, 5], [row[0] for row in self.db.execute("SELECT id FROM recuerdos ORDER BY id")])

    def test_shared_chronology_excludes_configuration_and_preserves_old_date(self):
        self.records((1, "Manifiesto", '["manifiesto"]', 1000),
                     (2, "Primera conversación", '["pcloud","user_message"]', 2000),
                     (3, "Actual", '[]', 3000),
                     (4, "Investigación", r'["investigacion_pu\u0062lica"]', 500),
                     (5, "Metadatos rotos", '[malformed]', 250))
        excluded = {"manifiesto", "identidad_creativa", "investigacion_publica", "fuentes_externas", "sintesis_agente", "consolidacion_semantica"}
        # Run both actual chronological paging queries; Java verifies decoded tags.
        for method, time, first_id, expected in (("sharedFirstPage", -(2**63), -(2**31), 2),
                                                ("sharedLastPage", 2**63-1, 2**31-1, 3)):
            rows = self.db.execute(query("RecuerdoDao", method), {"time": time, "afterId": first_id}).fetchall()
            valid = [r for r in rows if tag_list(r[2]) is not None and not excluded.intersection(tag_list(r[2]))]
            self.assertEqual(expected, valid[0][0])
            if expected == 2:
                self.assertEqual("Primera conversación", valid[0][1])

    def test_room_4_to_5_migration_preserves_memory_and_revision_state(self):
        self.records((7, "Mi nombre es Alex Ejemplo", '["profile:name"]', 1234))
        source = (DAO_ROOT / "MemoryMigrations.java").read_text(encoding="utf-8")
        sql = re.search(r'db.execSQL\("([^"\\]+)"\)', source).group(1)
        self.db.execute(sql)
        self.db.execute("INSERT INTO memory_sync_state VALUES ('profile:name', 2000, 1)")
        row = self.db.execute(query("MemorySyncStateDao", "get"), {"key": "profile:name"}).fetchone()
        self.assertEqual(("profile:name", 2000, 1), row)
        self.assertEqual(7, self.db.execute(query("RecuerdoDao", "primerRecuerdo")).fetchone()[0])

    def test_legacy_copy_cleanup_preserves_unrelated_or_distant_records(self):
        self.records((1, "Dato", '["pcloud","memoria_manual"]', 1001),
                     (2, "Dato", '["hecho_usuario"]', 1000),
                     (3, "Dato", '["pcloud","memoria_manual"]', 10000),
                     (4, "Dato", '["pcloud","memoria_manual","hecho_usuario"]', 1002),
                     (5, "Otro", '["pcloud","memoria_manual"]', 1000))
        # Actual near-candidate query is now read-only. Only a transport-only
        # legacy record qualifies for cleanup; JVM importer tests execute the real rule.
        rows = self.db.execute(query("RecuerdoDao", "nearCandidates"),
                               {"time": 1000, "text": "Dato", "afterId": 0}).fetchall()
        self.assertEqual([1, 2, 4], [r[0] for r in rows])
        for row in rows:
            tags = set(tag_list(row[2]) or [])
            if tags & {"pcloud", "diario_local"} and tags & {"memoria_manual", "memoria_auto"} and not tags - {"pcloud", "diario_local", "memoria_manual", "memoria_auto"}:
                self.db.execute(query("RecuerdoDao", "eliminarId"), {"id": row[0]})
        self.assertEqual([2, 3, 4, 5], [row[0] for row in self.db.execute("SELECT id FROM recuerdos ORDER BY id")])

    def test_graph_search_reads_label_summary_tags_and_applies_limit(self):
        self.db.executemany("INSERT INTO knowledge_nodes VALUES (?, ?, ?, ?, ?, ?)", [
            (1, "telescopio", "", "[]", 2, 1000),
            (2, "equipo", "telescopio óptico", "[]", 5, 1000),
            (3, "compra", "", '["telescopio"]', 3, 2000),
        ])
        rows = self.db.execute(query("KnowledgeNodeDao", "buscarPorTexto"),
                               {"texto": "telescopio", "limit": 2}).fetchall()
        self.assertEqual([2, 3], [row[0] for row in rows])
        self.assertEqual(1, self.db.execute(query("KnowledgeNodeDao", "findById"), {"id": 1}).fetchone()[0])

    def test_graph_edges_include_incoming_links_and_limit_by_weight(self):
        self.db.executemany("INSERT INTO knowledge_relations VALUES (?, ?, ?, ?, ?)", [
            (1, 2, 1, 0.9, 1000), (2, 1, 3, 0.8, 2000), (3, 4, 5, 1.0, 3000),
        ])
        rows = self.db.execute(query("KnowledgeRelationDao", "relacionesDeNodo"),
                               {"nodeId": 1, "limit": 1}).fetchall()
        self.assertEqual([1], [row[0] for row in rows])


if __name__ == "__main__":
    unittest.main()
