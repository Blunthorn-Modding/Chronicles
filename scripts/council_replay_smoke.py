"""Verify the shipped House directory and replay through the native menu on a disposable save."""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import shutil
import socket
import subprocess
import time
import zipfile

import fabric_smoke
import workspace as w


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write(path, contents):
    path.write_text(json.dumps(contents, indent=2) + '\n', encoding='utf-8')


def fixture(host, jars, fresh):
    root = fabric_smoke._stage(w)
    (root / '.council-live-replay-fixture').write_text('Disposable Council replay fixture\n', encoding='utf-8')
    props = root / 'server.properties'
    props.write_text(props.read_text(encoding='utf-8').replace('25575', '25576'), encoding='utf-8')
    voice = root / 'config/voicechat/voicechat-server.properties'
    voice.write_text(voice.read_text(encoding='utf-8').replace('24455', '24456'), encoding='utf-8')
    for mod in (root / 'mods').glob('*.jar'):
        if mod.name.startswith(('chronicle_core-', 'quiet_below-', 'last_council-')):
            mod.unlink()
    for name in host.namelist():
        if name.startswith('overrides/config/chronicle/'):
            target = root / name.split('/', 1)[1]
        elif not fresh and name.startswith('overrides/saves/Chronicle-Council-Review/'):
            target = root / 'world' / name.split('/', 3)[3]
        elif fresh and name.startswith(('overrides/mods/chronicle_core-', 'overrides/mods/last_council-')):
            target = root / 'mods' / Path(name).name
        else:
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(host.read(name))
    if fresh:
        return root
    for jar in jars:
        shutil.copy2(jar, root / 'mods' / jar.name)
    stores = root / 'world/chronicle/last-council'
    catalogue = read(root / 'config/chronicle/last-council/houses.json')['houses']
    ids = [item['id'] for item in catalogue] if isinstance(catalogue, list) else list(catalogue)
    assignments = {}
    for name, house in zip(('ChronicleFabricA', 'ChronicleFabricB'), ids, strict=False):
        player = fabric_smoke.offline_uuid(name)
        assignments[player] = {'owner': player, 'houseId': house, 'councilMember': True, 'candidate': True}
    write(stores / 'roster.json', {'schema': 1, 'revision': 2, 'assignments': assignments})
    return root


def await_log(server, log, expected, after=0, timeout=90):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline and server.poll() is None:
        if expected in log.read_text(encoding='utf-8', errors='replace')[after:]:
            return
        time.sleep(.15)
    raise RuntimeError(f'Server response {expected!r} missing from {log}')


def command(server, log, text, expected):
    after = len(log.read_text(encoding='utf-8', errors='replace'))
    server.stdin.write(text + '\n')
    server.stdin.flush()
    await_log(server, log, expected, after, timeout=25)


def run(host_path, version, core_version, modes=('fresh', 'live')):
    w.require_eula()
    w.validate_server_runtime()
    with socket.socket() as socket_probe:
        socket_probe.bind(('127.0.0.1', 25576))
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as socket_probe:
        socket_probe.bind(('127.0.0.1', 24456))
    jars = [w.REPO / 'core/build/libs' / f'chronicle_core-{core_version}.jar',
            w.REPO / 'campaigns/last-council/build/libs' / f'last_council-{version}.jar']
    launch = read(w.REPO / 'campaigns/last-council/build/smoke/client-launch.json')
    reports = w.REPORTS / ('council-live-replay-' + version)
    reports.mkdir(exist_ok=True)
    report = {'result': 'FAIL', 'jars': {jar.name: w.digest(jar) for jar in jars}, 'checks': [], 'fixtures': []}
    try:
        with zipfile.ZipFile(host_path) as host:
            for mode in modes:
                root = fixture(host, jars, mode == 'fresh')
                report['fixtures'].append(str(root))
                temp = root / 'tmp'
                temp.mkdir()
                args = w.server_command()
                args[1:1] = ['-Djava.io.tmpdir=' + str(temp), '-Djna.tmpdir=' + str(temp)]
                log = reports / (mode + '-server.log')
                result = reports / (mode + '-client.json')
                result.unlink(missing_ok=True)
                with log.open('w', encoding='utf-8') as log_file:
                    server = subprocess.Popen(args, cwd=root, env=w.env(), stdin=subprocess.PIPE,
                                              stdout=log_file, stderr=subprocess.STDOUT, text=True, encoding='utf-8')
                    client = None
                    live = root / 'world/chronicle'
                    try:
                        await_log(server, log, 'Done (')
                        if mode == 'live':
                            command(server, log, 'chronicle session start', 'Started Chronicle session 1.')
                            command(server, log, 'chronicle session replay confirm', 'Finish play before preparing a replay.')
                            command(server, log, 'chronicle flags set test:replay true', 'Chronicle flag test:replay = true.')
                            command(server, log, 'forceload add 32 32', 'to be force loaded')
                            command(server, log, 'setblock 32 72 32 minecraft:chest', 'Changed the block at')
                            command(server, log, 'item replace block 32 72 32 container.0 with minecraft:diamond 7', 'Diamond')
                            command(server, log, 'forceload add -2 -3 2 -3', 'to be force loaded')
                            command(server, log, 'fill -2 65 -3 2 68 -3 minecraft:stone', 'Successfully filled 20 block(s)')
                            command(server, log, 'chronicle session end', 'Ended Chronicle session 1.')
                            before_files = {name: (live / name).read_bytes() for name in (
                                'authoring.json', 'last-council/treaty-lecterns.json', 'player-roles.yaml')}
                        client = fabric_smoke._client(w, launch, root, reports, 'ChronicleFabricA', mode, {
                            'CHRONICLE_REPLAY_ROOT': str(root), 'CHRONICLE_REPLAY_MODE': mode,
                            'CHRONICLE_REPLAY_SMOKE': str(result),
                        })
                        fabric_smoke._await_clients([client], [result], timeout=180)
                        report['checks'].append(read(result)['detail'])
                        if mode == 'live':
                            command(server, log, 'chronicle session status', 'inactive; number=0')
                            command(server, log, 'data get block 32 72 32 Items', 'minecraft:diamond')
                            assert not read(live / 'campaign-state.json')['flags']['test:replay']
                            archive, = live.parent.glob('chronicle-replays/*/previous-run')
                            assert read(archive / 'campaign-state.json')['flags']['test:replay']
                            assert (archive / 'last-council/cast.json').is_file()
                            assert not (live / 'last-council/cast.json').exists()
                            assert all((live / name).read_bytes() == old for name, old in before_files.items())
                            state = read(live / 'last-council/proceedings.json')['state']
                            assert state['votingRegion'] == 'council' and state['lecterns'] == ['motions']
                            report['checks'].append('The same server kept the map, chest contents and lecterns and archived the old cast and flag.')
                    finally:
                        if client is not None:
                            process, output = client
                            if process.poll() is None:
                                process.terminate()
                                process.wait(timeout=30)
                            output.close()
                        fabric_smoke._stop(server)
        report['result'] = 'PASS'
    finally:
        write(reports / 'result.json', report)
        print(reports / 'result.json', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--host-pack', required=True, type=Path)
    parser.add_argument('--version', required=True)
    parser.add_argument('--core-version')
    parser.add_argument('--mode', choices=('fresh', 'live'))
    cli = parser.parse_args()
    run(cli.host_pack, cli.version, cli.core_version or cli.version, (cli.mode,) if cli.mode else ('fresh', 'live'))
