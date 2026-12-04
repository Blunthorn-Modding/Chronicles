"""Exercise vessel inspection and durable preparation across two loaded worlds."""

from datetime import datetime, timezone
import json
import re
import shutil
import subprocess
import time

import fabric_smoke as fabric
import workspace as workspace


def write_fixture(root):
    state = root / 'world' / 'chronicle'
    state.mkdir(parents=True)
    source = 'minecraft:overworld'
    destination = 'minecraft:the_nether'
    sites = [
        dict(type='region', id='hull', dimension=source, revision=1,
             min=dict(x=1000, y=100, z=1000), max=dict(x=1003, y=100, z=1000)),
        dict(type='location', id='dock', dimension=source, revision=2, x=1000, y=100, z=1000, yaw=0, pitch=0),
        dict(type='location', id='landing', dimension=destination, revision=3, x=1000, y=120, z=1000, yaw=0, pitch=0),
        dict(type='location', id='nearby', dimension=source, revision=4, x=1001, y=100, z=1000, yaw=0, pitch=0),
    ]
    (state / 'authoring.json').write_text(json.dumps(dict(schemaVersion=1, revision=4, sites=sites)), encoding='utf-8')
    destinations = [
        dict(id='dock', label='Dock', dimension=source, landingPoint='dock', pointRevision=2),
        dict(id='landing', label='Landing', dimension=destination, landingPoint='landing', pointRevision=3),
        dict(id='stale', label='Stale', dimension=destination, landingPoint='landing', pointRevision=2),
        dict(id='nearby', label='Nearby', dimension=source, landingPoint='nearby', pointRevision=4),
    ]
    routes = [dict(id='test:' + item['id'], **{'from': 'dock'}, to=item['id'], costs=[]) for item in destinations[1:]]
    config = state / 'journey.json'
    config.write_text(json.dumps(dict(schema=1, destinations=destinations, routes=routes)), encoding='utf-8')
    return config


def run():
    workspace.require_eula()
    workspace.validate_server_runtime()
    workspace.validate_managed_mod_names()
    version = next(line.split('=', 1)[1] for line in (workspace.REPO / 'gradle.properties').read_text().splitlines()
                   if line.startswith('mod_version='))
    journey_jar = workspace.REPO / 'campaigns' / 'journey' / 'build' / 'libs' / f'chronicle_journey-{version}.jar'
    workspace.validate_mod_target(journey_jar)
    root = fabric._stage(workspace)
    for path in (root / 'mods').glob('quiet_below-*.jar'):
        path.unlink()
    shutil.copy2(journey_jar, root / 'mods' / journey_jar.name)
    config = write_fixture(root)
    before = config.read_bytes()
    temporary = root / 'tmp'
    temporary.mkdir()
    launch = workspace.server_command()
    launch[1:1] = ['-Djava.io.tmpdir=' + str(temporary), '-Djna.tmpdir=' + str(temporary)]
    report = workspace.REPORTS / ('journey-inspection-' + datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%S%fZ'))
    report.mkdir(parents=True)
    log_path = report / 'server.log'
    print(f'Fixture: {root}\nReport: {report}', flush=True)
    result = dict(result='FAIL', fixture=str(root), checks=[], journey_sha256=workspace.digest(journey_jar),
                  limits=['operator console', 'vanilla dimensions', 'preparation only'])
    try:
        with log_path.open('w', encoding='utf-8') as log:
            def start_server():
                return subprocess.Popen(launch, cwd=root, env=workspace.env(), stdin=subprocess.PIPE,
                                        stdout=log, stderr=subprocess.STDOUT, text=True, encoding='utf-8')

            server = start_server()
            try:
                def wait_for(expected, offset=0, timeout=30):
                    end = time.monotonic() + timeout
                    while time.monotonic() < end and server.poll() is None:
                        lines = log_path.read_text(encoding='utf-8', errors='replace')[offset:]
                        if expected in lines:
                            return lines
                        time.sleep(0.2)
                    raise RuntimeError(f'Missing {expected!r}; inspect {log_path}')

                def command(text, expected):
                    offset = len(log_path.read_text(encoding='utf-8', errors='replace'))
                    server.stdin.write(text + '\n')
                    server.stdin.flush()
                    lines = wait_for(expected, offset)
                    result['checks'].append(expected)
                    return lines

                def inspect(route, expected):
                    command(f'chronicle journey inspect "test:{route}" hull', expected)

                def wait_for_chunk(dimension, y):
                    message = f'Fixture chunk loaded in {dimension}'
                    offset = len(log_path.read_text(encoding='utf-8', errors='replace'))
                    for _ in range(20):
                        server.stdin.write(f'execute in {dimension} if loaded 1000 {y} 1000 run say {message}\n')
                        server.stdin.flush()
                        time.sleep(0.5)
                        if message in log_path.read_text(encoding='utf-8', errors='replace')[offset:]:
                            return
                    raise RuntimeError(f'Fixture chunk failed to load in {dimension}; inspect {log_path}')

                wait_for('Loaded Journey configuration with 4 destinations and 3 routes', timeout=100)
                inspect('stale', 'Landing Point changed')
                inspect('nearby', 'footprints overlap')
                command('forceload add 1000 1000', 'Marked chunk')
                # The test alone supplies chunk tickets. Inspecting the route never adds them.
                wait_for_chunk('minecraft:overworld', 100)
                inspect('landing', 'Footprint chunk is unloaded in minecraft:the_nether')
                command('execute in minecraft:the_nether run forceload add 1000 1000', 'Marked chunk')
                wait_for_chunk('minecraft:the_nether', 120)
                command('execute in minecraft:the_nether run fill 1000 120 1000 1003 120 1000 barrier replace', 'Successfully filled 4 block(s)')
                command('execute in minecraft:the_nether run fill 1000 120 1000 1003 120 1000 air replace', 'Successfully filled 4 block(s)')
                command('setblock 1000 100 1000 oak_planks', 'Changed the block')
                command('setblock 1001 100 1000 chest', 'Changed the block')
                command('item replace block 1001 100 1000 container.0 with minecraft:diamond 7', 'Replaced')
                command('setblock 1002 100 1000 lectern[has_book=true]{Book:{id:"minecraft:writable_book",count:1,'
                        'components:{"minecraft:writable_book_content":{pages:["Journey log"]}}}}', 'Changed the block')
                command('data get block 1002 100 1000 Book.components', 'Journey log')
                inspect('landing', 'Vessel inspection passed: 3 blocks, 2 block entities')
                command('execute in minecraft:the_nether if block 1001 120 1000 air', 'Test passed')
                command('data get block 1001 100 1000 Items[0].count', 'following block data: 7')
                command('data get block 1002 100 1000 Book.components', 'Journey log')
                prefix = 'chronicle journey transfer '
                prepare = prefix + 'prepare "test:landing" hull'
                prepared = command(prepare, 'Prepared Journey transfer ')
                transfer_id = re.search(r'Prepared Journey transfer ([0-9a-f-]{36})', prepared).group(1)
                result['transfer_id'] = transfer_id
                journal = config.with_name('journey-transfer.bin')
                evidence = journal.read_bytes()
                command(prepare, 'is already prepared')
                command(prefix + 'verify ' + transfer_id, 'matches both live footprints')
                command('execute in minecraft:the_nether run setblock 1003 120 1000 stone', 'Changed the block')
                inspect('landing', 'Landing footprint is occupied')
                command(prefix + 'verify ' + transfer_id, 'Landing footprint is occupied')
                command('execute in minecraft:the_nether if block 1003 120 1000 stone', 'Test passed')
                command('execute in minecraft:the_nether run setblock 1003 120 1000 air', 'Changed the block')

                fabric._stop(server)
                offset = len(log_path.read_text(encoding='utf-8', errors='replace'))
                server = start_server()
                wait_for('Loaded Journey configuration with 4 destinations and 3 routes', offset, timeout=100)
                wait_for_chunk('minecraft:overworld', 100)
                wait_for_chunk('minecraft:the_nether', 120)
                command(prefix + 'status', f'Prepared Journey transfer {transfer_id} for route')
                command(prefix + 'verify ' + transfer_id, 'matches both live footprints')
                command('item replace block 1001 100 1000 container.0 with minecraft:diamond 8', 'Replaced')
                command(prefix + 'verify ' + transfer_id, 'Source vessel or cargo changed since preparation')
                command('execute in minecraft:the_nether if block 1001 120 1000 air', 'Test passed')
                if journal.read_bytes() != evidence:
                    raise RuntimeError('Restart or rejected verification altered the draft')
                command(prefix + 'discard 00000000-0000-0000-0000-000000000000', 'No prepared transfer matches')
                command(prefix + 'discard ' + transfer_id, 'Discarded prepared Journey transfer')
                command(prefix + 'status', 'No Journey transfer is prepared')
            finally:
                fabric._stop(server)
        if config.read_bytes() != before:
            raise RuntimeError('Inspection altered the authored Journey configuration')
        result['result'] = 'PASS'
    finally:
        (report / 'result.json').write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
    print(f'PASS: {report / "result.json"}', flush=True)


if __name__ == '__main__':
    run()
