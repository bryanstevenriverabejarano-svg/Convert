import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import salve_nodo_app as app


class NodeReadinessTests(unittest.TestCase):
    def test_require_available_host_ram_including_margin(self):
        for free in (None, float('nan'), 1.5, 4.0):
            report = app.readiness(16, free, 3_450_000_000, True, True)
            self.assertEqual('NO_VERIFICADO_O_BLOQUEADO', report['estado'])
            self.assertFalse(report['inferencia_verificada'])
        report = app.readiness(16, 5.0, 3_450_000_000, True, True)
        self.assertEqual(4.95, report['ram_minima_estimada_gb'])
        self.assertEqual('LISTO_PARA_INTENTAR', report['estado'])
        self.assertFalse(report['inferencia_verificada'])

    def test_absence_never_claims_ready(self):
        for model, server, requested in [(None, True, True), (1, False, True), (None, True, False)]:
            self.assertEqual('NO_VERIFICADO_O_BLOQUEADO',
                             app.readiness(16, 12, model, server, requested)['estado'])

    def test_diagnostic_without_configuration_or_service_start(self):
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp)
            model, backend = path / 'model.gguf', path / 'llama-server.exe'
            model.write_bytes(b'fixture')
            backend.write_bytes(b'fixture')
            output = io.StringIO()
            with (patch.object(app, 'CONFIG') as config,
                  patch.object(app, 'configure') as configure,
                  patch.object(app, 'prepare') as prepare,
                  patch.object(app, 'open_qr') as qr,
                  patch.object(app, 'start_llama') as launch,
                  patch.object(app.node, 'main') as serve,
                  patch.object(app.hardware, 'ram_gb', return_value=(16, 8)),
                  patch.object(app.hardware, 'gpus') as gpu,
                  patch.object(app.network, 'lan_ip') as discovery,
                  patch.object(app.subprocess, 'Popen') as process,
                  patch.object(app.socket, 'socket') as sock,
                  contextlib.redirect_stdout(output)):
                self.assertEqual(0, app.run(['--diagnostico', '--modelo', str(model), '--llama-server', str(backend)]))
                for mock in (config, configure, prepare, qr, launch, serve, gpu, discovery, process, sock):
                    self.assertFalse(mock.mock_calls)
            result = json.loads(output.getvalue())
            self.assertTrue(result['modelo_presente'])
            self.assertTrue(result['backend_presente'])
            self.assertFalse(result['inferencia_verificada'])
            self.assertNotIn(str(model), output.getvalue())
            self.assertNotIn(str(backend), output.getvalue())

    def test_projector_not_text_model(self):
        with tempfile.TemporaryDirectory() as folder:
            projector = Path(folder) / 'mmproj-test.gguf'
            projector.write_bytes(b'fixture')
            self.assertIsNone(app.model_size(projector))

    def test_start_guard_does_not_spawn_on_low_ram(self):
        with (patch.object(app.hardware, 'ram_gb', return_value=(16, 1.5)),
              patch.object(app, 'model_size', return_value=3_450_000_000),
              patch.object(app, 'backend_present', return_value=True),
              patch.object(app.subprocess, 'Popen') as popen):
            with self.assertRaises(RuntimeError):
                app.start_llama({'model_file': 'model.gguf', 'llama_server': 'llama-server.exe'})
            popen.assert_not_called()

    def test_bind_is_explicit_private_ipv4(self):
        for address in ('', '0.0.0.0', '127.0.0.1', '8.8.8.8', '::', 'example.com'):
            with self.assertRaises(ValueError):
                app.local_bind({'local_host': address})
        self.assertEqual('192.168.1.20', app.local_bind({'local_host': '192.168.1.20'}))

    def test_explicit_remote_pairing_does_not_expand_bind(self):
        paths = {name: Path('/x') / name for name in ('nodo.pem', 'nodo.key', 'ca.pem', 'token', 'token-ubicacion')}
        config = dict(port=8443, model='demo', local_host='10.1.2.3', remote_host='example.net')
        args = app.node_args(config, paths)
        self.assertEqual('10.1.2.3', args[args.index('--bind') + 1])
        self.assertEqual('http://127.0.0.1:8080', args[args.index('--backend') + 1])
        self.assertIn('--client-ca', args)
        self.assertIn('--token-file', args)
        self.assertNotIn('--announce-ip', args)


if __name__ == '__main__':
    unittest.main()
