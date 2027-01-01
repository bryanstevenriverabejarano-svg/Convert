"""Execute the actual Room DAO query strings on SQLite; no Android runtime needed."""
import json
from pathlib import Path
import re
import sqlite3
import unittest


DAO_ROOT = Path(__file__).resolve().parents[1] / "app/src/main/java/salve/data/db"


def query(dao, method):
    source = (DAO_ROOT / (dao + ".java")).read_text(encoding="utf-8")
    expression = r'@Query\("((?:\\.|[^"\\])*)"\)\s+[\w<>]+\s+' + re.escape(method) + r'\('
    match = re.search(expression, source)
    if match:
        return json.loads('"' + match.group(1) + '"')
    # Persistent FTS5 lexical search uses the actual bound Room raw query rather than @Query.
    bound = r'default\s+[\w<>]+\s+' + re.escape(method) + r'\([^)]*\)\s*\{\s*return lexicalRows\(bound\("((?:\\.|[^"\\])*)",expression,personal,limite\)\);'
    match = re.search(bound, source)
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

    def test_oldest_index_window_retains_personal_scope_and_dated_order(self):
        # Test the same SQL against the persistent FTS5 engine used by schema v9.
        # The Android instrumentation tests separately validate the bundled driver and migration/trigger shape.
        self.db.execute("CREATE VIRTUAL TABLE recuerdos_fts USING fts5(frase, tokenize=unicode61)")
        rows = [(1, "cobre antiguo", "[]", 1), (2, "cobre público", '["fuentes_externas"]', 2),
                (3, "cobre sin fecha", "[]", 0)]
        rows += [(i, f"cobre reciente {i}", "[]", i) for i in range(4, 65)]
        self.records(*rows)
        self.db.executemany("INSERT INTO recuerdos_fts(rowid, frase) VALUES (?, ?)",
                            [(r[0], r[1]) for r in rows])
        # The DAO binds expression, personal, limit in this exact positional order.
        args = ('"cobre"', 1, 8)
        old = self.db.execute(query("RecuerdoDao", "buscarIndiceAntiguos"), args).fetchall()
        recent = self.db.execute(query("RecuerdoDao", "buscarIndice"), args).fetchall()
        self.assertEqual(1, old[0][0])
        self.assertEqual(64, recent[0][0])
        self.assertNotIn(2, [row[0] for row in old])
        self.assertNotIn(2, [row[0] for row in recent])
        self.assertNotIn(3, [row[0] for row in old])
        self.assertEqual([1,4,5,6,7,8,9,10], [row[0] for row in old])
        self.assertEqual(list(range(64,56,-1)), [row[0] for row in recent])
        all_old = self.db.execute(query("RecuerdoDao", "buscarIndiceAntiguos"), ('"cobre"', 0, 100)).fetchall()
        self.assertIn(2, [row[0] for row in all_old])
        self.assertEqual(3, all_old[-1][0])  # Undated entries are not mistaken for the earliest dated episode.
        self.assertEqual(8, len(old))
        self.assertEqual(8, len(recent))

    def test_chronology_and_recent_search_use_timestamp_then_id(self):
        self.records((9, "proyecto último", "[]", 3000), (2, "proyecto primero", "[]", 1000),
                     (1, "proyecto intermedio", "[]", 2000), (3, "proyecto empate", "[]", 1000))
        self.assertEqual(2, self.db.execute(query("RecuerdoDao", "primerRecuerdo")).fetchone()[0])
        self.assertEqual(9, self.db.execute(query("RecuerdoDao", "ultimoRecuerdo")).fetchone()[0])
        rows = self.db.execute(query("RecuerdoDao", "buscarRecientes"),
                               {"palabraClave": "proyecto", "limite": 3}).fetchall()
        self.assertEqual([9, 1, 3], [row[0] for row in rows])

    def test_profile_lookup_has_exact_literal_tag_and_latest_version(self):
        self.records((1, "antes", '["profile:preference_cafe"]', 1000),
                     (2, "vigente", '["hecho_usuario","profile:preference_cafe"]', 2000),
                     (3, "prefijo", '["profile:preference_cafeteria"]', 4000),
                     (4, "comodín", '["profile:preferenceXcafe"]', 5000))
        row = self.db.execute(query("RecuerdoDao", "ultimoPorEtiqueta"),
                              {"etiqueta": "profile:preference_cafe"}).fetchone()
        self.assertEqual((2, "vigente"), row[:2])

    def test_delete_does_not_remove_prefix_or_underscore_neighbours(self):
        self.records((1, "café", '["profile:preference_cafe"]', 1000),
                     (2, "cafetería", '["profile:preference_cafeteria"]', 2000),
                     (3, "distinto", '["profile:preferenceXcafe"]', 3000))
        self.db.execute(query("RecuerdoDao", "eliminarPorEtiqueta"),
                        {"etiqueta": "profile:preference_cafe"})
        self.assertEqual([2, 3], [row[0] for row in self.db.execute("SELECT id FROM recuerdos ORDER BY id")])

    def test_shared_chronology_excludes_configuration_and_preserves_old_date(self):
        self.records((1, "Manifiesto", '["manifiesto"]', 1000),
                     (2, "Primera conversación", '["pcloud","user_message"]', 2000),
                     (3, "Actual", '[]', 3000))
        row = self.db.execute(query("RecuerdoDao", "primerRecuerdoCompartido")).fetchone()
        self.assertEqual((2, "Primera conversación"), row[:2])

    def test_room_4_to_5_migration_preserves_memory_and_revision_state(self):
        self.records((7, "Mi nombre es Bryan", '["profile:name"]', 1234))
        source = (DAO_ROOT / "MemoryMigrations.java").read_text(encoding="utf-8")
        # Read the literal SQL in the exact versioned migration, not the generic migration executor.
        match = re.search(r'FROM_4_TO_5\s*=\s*migration\(4,5,\s*"((?:\\.|[^"\\])*)"\);', source)
        self.assertIsNotNone(match, "Missing exact Room 4->5 migration SQL")
        self.db.execute(json.loads('"' + match.group(1) + '"'))
        self.db.execute("INSERT INTO memory_sync_state VALUES ('profile:name', 2000, 1)")
        row = self.db.execute(query("MemorySyncStateDao", "get"), {"key": "profile:name"}).fetchone()
        self.assertEqual(("profile:name", 2000, 1), row)
        self.assertEqual(7, self.db.execute(query("RecuerdoDao", "primerRecuerdo")).fetchone()[0])

    def test_legacy_copy_cleanup_preserves_unrelated_or_distant_records(self):
        self.records((1, "Dato", '["pcloud","memoria_manual"]', 1001),
                     (2, "Dato", '["hecho_usuario"]', 1000),
                     (3, "Dato", '["pcloud","memoria_manual"]', 10000))
        self.db.execute(query("RecuerdoDao", "deleteLegacyCopies"), {"time": 1000, "text": "Dato"})
        self.assertEqual([2, 3], [row[0] for row in self.db.execute("SELECT id FROM recuerdos ORDER BY id")])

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
