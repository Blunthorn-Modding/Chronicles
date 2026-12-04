"""Exercise vessel inspection and durable preparation across two loaded worlds."""

from datetime import datetime, timezone
import argparse
import json
from pathlib import Path
import re
import shutil
import socket
import struct
import subprocess
import time
import uuid

import fabric_smoke as fabric
import workspace as workspace


MULTIWORLD_ARTIFACTS = {
    'Multiworld-Fabric-bundle.jar': '519861b4439f76a9eaffafc4e6199b2672be6ac18ab9d933287a1e287729b23129736f8f28ea5e09d0d1b23119a12d921f94ee7881dbcd83b719931baa16ef87',
    'iCommon-Fabric-bundle.jar': '5d7bf4acc2f7518aa570a3074c0f33f07d2ca9490dc4088520255d04fc0759713622b5d62a511f246add0eb5c33d3d750cf126c8a745edd0735a81b3f50b083f',
}


def assert_admission_held():
    def varint(value):
        result = bytearray()
        while value >= 128:
            result.append((value & 127) | 128)
            value >>= 7
        result.append(value)
        return bytes(result)

    def frame(payload):
        return varint(len(payload)) + payload

    address = b'127.0.0.1'
    port = 25575
    user = b'JourneyProbe'
    handshake = b'\x00' + varint(workspace.LOCK['minecraft_protocol']) + varint(len(address)) + address + struct.pack('>HB', port, 2)
    login = b'\x00' + varint(len(user)) + user + uuid.UUID(fabric.offline_uuid(user.decode('ascii'))).bytes
    with socket.create_connection(('127.0.0.1', port), timeout=5) as connection:
        connection.sendall(frame(handshake) + frame(login))
        message = b''
        while len(message) < 8192:
            part = connection.recv(4096)
            if not part:
                break
            message += part
            if b'A Journey vessel transfer is awaiting recovery' in message:
                return
    raise RuntimeError('Journey did not send the transfer hold disconnect message')


def write_fixture(root, destination):
    state = root / 'world' / 'chronicle'
    state.mkdir(parents=True)
    source = 'minecraft:overworld'
    sites = [
        dict(type='region', id='hull', dimension=source, revision=1,
             min=dict(x=1000, y=100, z=1000), max=dict(x=1003, y=100, z=1000)),
        dict(type='location', id='dock', dimension=source, revision=2, x=1000, y=100, z=1000, yaw=0, pitch=0),
        dict(type='location', id='landing', dimension=destination, revision=3, x=1000, y=120, z=1000, yaw=0, pitch=0),
        dict(type='location', id='nearby', dimension=source, revision=4, x=1001, y=100, z=1000, yaw=0, pitch=0),
        dict(type='region', id='hull_arrived', dimension=destination, revision=5,
             min=dict(x=1000, y=120, z=1000), max=dict(x=1003, y=120, z=1000)),
    ]
    (state / 'authoring.json').write_text(json.dumps(dict(schemaVersion=1, revision=5, sites=sites)), encoding='utf-8')
    destinations = [
        dict(id='dock', label='Dock', dimension=source, landingPoint='dock', pointRevision=2),
        dict(id='landing', label='Landing', dimension=destination, landingPoint='landing', pointRevision=3),
        dict(id='stale', label='Stale', dimension=destination, landingPoint='landing', pointRevision=2),
        dict(id='nearby', label='Nearby', dimension=source, landingPoint='nearby', pointRevision=4),
    ]
    routes = [dict(id='test:' + item['id'], **{'from': 'dock'}, to=item['id'], costs=[]) for item in destinations[1:]]
    routes.append(dict(id='test:return', **{'from': 'landing'}, to='dock', costs=[dict(item='minecraft:diamond', count=3)]))
    config = state / 'journey.json'
    config.write_text(json.dumps(dict(schema=1, destinations=destinations, routes=routes)), encoding='utf-8')
    return config


def run(multiworld_dir=None):
    workspace.require_eula()
    workspace.validate_server_runtime()
    workspace.validate_managed_mod_names()
    version = next(line.split('=', 1)[1] for line in (workspace.REPO / 'gradle.properties').read_text().splitlines()
                   if line.startswith('mod_version='))
    journey_jar = workspace.REPO / 'campaigns' / 'journey' / 'build' / 'libs' / f'chronicle_journey-{version}.jar'
    workspace.validate_mod_target(journey_jar)
    if multiworld_dir:
        for name, digest in MULTIWORLD_ARTIFACTS.items():
            if workspace.digest(multiworld_dir / name, 'sha512') != digest:
                raise RuntimeError(f'Unexpected checksum for {name}')
    root = fabric._stage(workspace)
    for path in (root / 'mods').glob('quiet_below-*.jar'):
        path.unlink()
    shutil.copy2(journey_jar, root / 'mods' / journey_jar.name)
    destination = 'journey:probe' if multiworld_dir else 'minecraft:the_nether'
    config = write_fixture(root, destination)
    if multiworld_dir:
        for name in MULTIWORLD_ARTIFACTS:
            shutil.copy2(multiworld_dir / name, root / 'mods' / name)
        (root / 'world/dimensions/journey/probe').mkdir(parents=True)
        managed_world = root / 'config/multiworld/worlds/journey/probe.yml'
        managed_world.parent.mkdir(parents=True)
        managed_world.write_text('environment: NORMAL\nseed: 1234\ncustom_generator: FLAT\n', encoding='utf-8')
    before = config.read_bytes()
    temporary = root / 'tmp'
    temporary.mkdir()
    launch = workspace.server_command()
    launch[1:1] = ['-Djava.io.tmpdir=' + str(temporary), '-Djna.tmpdir=' + str(temporary),
                   '-Dchronicle.journey.enableUnoccupiedTransfer=true']
    report = workspace.REPORTS / ('journey-inspection-' + datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%S%fZ'))
    report.mkdir(parents=True)
    log_path = report / 'server.log'
    print(f'Fixture: {root}\nReport: {report}', flush=True)
    result = dict(result='FAIL', fixture=str(root), checks=[], journey_sha256=workspace.digest(journey_jar),
                  destination=destination, limits=['operator console', 'empty dedicated server and one fuel container'])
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
                    text = text.replace('minecraft:the_nether', destination)
                    expected = expected.replace('minecraft:the_nether', destination)
                    offset = len(log_path.read_text(encoding='utf-8', errors='replace'))
                    server.stdin.write(text + '\n')
                    server.stdin.flush()
                    lines = wait_for(expected, offset)
                    result['checks'].append(expected)
                    return lines

                def inspect(route, expected):
                    command(f'chronicle journey inspect "test:{route}" hull', expected)

                def wait_for_chunk(dimension, y):
                    dimension = dimension.replace('minecraft:the_nether', destination)
                    message = f'Fixture chunk loaded in {dimension}'
                    offset = len(log_path.read_text(encoding='utf-8', errors='replace'))
                    for _ in range(20):
                        server.stdin.write(f'execute in {dimension} if loaded 1000 {y} 1000 run say {message}\n')
                        server.stdin.flush()
                        time.sleep(0.5)
                        if message in log_path.read_text(encoding='utf-8', errors='replace')[offset:]:
                            return
                    raise RuntimeError(f'Fixture chunk failed to load in {dimension}; inspect {log_path}')

                def load_restart_chunks():
                    wait_for_chunk('minecraft:overworld', 100)
                    if multiworld_dir:
                        # The managed dimension did not restore the fixture's test ticket after reboot.
                        server.stdin.write(f'execute in {destination} run forceload remove 1000 1000\n')
                        server.stdin.flush()
                        command(f'execute in {destination} run forceload add 1000 1000', 'Marked chunk')
                    wait_for_chunk(destination, 120)

                ready = 'Loaded Journey configuration with 4 destinations and 4 routes'
                wait_for(ready, timeout=100)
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
                wait_for(ready, offset, timeout=100)
                load_restart_chunks()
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

                prepared = command(prepare, 'Prepared Journey transfer ')
                outbound = re.search(r'Prepared Journey transfer ([0-9a-f-]{36})', prepared).group(1)
                result['outbound_id'] = outbound
                command(prefix + 'commit ' + outbound, 'is committed')
                assert_admission_held()
                result['checks'].append('Login refused while destination was reserved')
                command(prefix + 'discard ' + outbound, 'Only an uncommitted draft can be discarded')
                command('execute in minecraft:the_nether run setblock 1003 120 1000 stone', 'Changed the block')
                command(prefix + 'resume ' + outbound, 'Journey evidence conflict')
                command('execute in minecraft:the_nether if block 1001 120 1000 air', 'Test passed')
                command('data get block 1001 100 1000 Items[0].count', 'following block data: 8')
                command('execute in minecraft:the_nether run setblock 1003 120 1000 air', 'Changed the block')
                command(prefix + 'resume ' + outbound, 'Journey destination saved')
                command('execute in minecraft:the_nether run data get block 1001 120 1000 Items[0].count', 'following block data: 8')

                # Interrupt only this disposable server after the destination save acknowledgement.
                server.kill()
                server.wait(timeout=15)
                offset = len(log_path.read_text(encoding='utf-8', errors='replace'))
                server = start_server()
                wait_for(ready, offset, timeout=100)
                load_restart_chunks()
                command(prefix + 'status', 'awaiting recovery at RETIRING')
                assert_admission_held()
                result['checks'].append('Login refused after restart during source retirement')
                command(prefix + 'resume ' + outbound, 'Journey vessel transfer complete')
                command('execute if block 1001 100 1000 air', 'Test passed')
                command('execute in minecraft:the_nether run data get block 1002 120 1000 Book.components', 'Journey log')
                command('execute in minecraft:the_nether run data get block 1001 120 1000 Items[0].count', 'following block data: 8')
                command(prefix + 'resume ' + outbound, 'is not awaiting a checkpoint')
                command('execute in minecraft:the_nether run setblock 1000 120 1000 air', 'Changed the block')
                return_prepare = prefix + 'prepare "test:return" hull_arrived'
                command(return_prepare, 'Specify a single chest or barrel')
                command('execute in minecraft:the_nether run item replace block 1001 120 1000 container.0 with minecraft:diamond 2', 'Replaced')
                command('execute in minecraft:the_nether run item replace block 1001 120 1000 container.1 with '
                        'minecraft:diamond[custom_name="Keepsake"] 4', 'Replaced')
                command(return_prepare + ' 1001 120 1000', 'fuel container is short 1 minecraft:diamond')
                command('execute in minecraft:the_nether run item replace block 1001 120 1000 container.0 with minecraft:diamond 9', 'Replaced')
                prepared = command(return_prepare + ' 1001 120 1000', 'Arrival cost: 3 minecraft:diamond')
                inbound = re.search(r'Prepared Journey transfer ([0-9a-f-]{36})', prepared).group(1)
                result['return_id'] = inbound
                command('execute in minecraft:the_nether run data get block 1001 120 1000 Items[{Slot:0b}].count', 'following block data: 9')
                command(prefix + 'commit ' + inbound, 'is committed')
                command(prefix + 'resume ' + inbound, 'Journey destination saved')
                command('data get block 1001 100 1000 Items[{Slot:0b}].count', 'following block data: 6')
                command('execute in minecraft:the_nether run data get block 1001 120 1000 Items[{Slot:0b}].count', 'following block data: 9')
                server.kill()
                server.wait(timeout=15)
                offset = len(log_path.read_text(encoding='utf-8', errors='replace'))
                server = start_server()
                wait_for(ready, offset, timeout=100)
                load_restart_chunks()
                command(prefix + 'status', 'awaiting recovery at RETIRING')
                command(prefix + 'resume ' + inbound, 'Journey vessel transfer complete')
                command('execute in minecraft:the_nether if block 1001 120 1000 air', 'Test passed')
                command('execute if block 1000 100 1000 air', 'Test passed')
                command('data get block 1001 100 1000 Items[{Slot:0b}].count', 'following block data: 6')
                command('data get block 1001 100 1000 Items[{Slot:1b}]', 'Keepsake')
                command('data get block 1002 100 1000 Book.components', 'Journey log')
                command('execute unless entity @e[type=minecraft:item]', 'Test passed')
                command('execute in minecraft:the_nether unless entity @e[type=minecraft:item]', 'Test passed')
            finally:
                fabric._stop(server)
        if config.read_bytes() != before:
            raise RuntimeError('Inspection altered the authored Journey configuration')
        result['result'] = 'PASS'
    finally:
        (report / 'result.json').write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
    print(f'PASS: {report / "result.json"}', flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--multiworld-dir', type=Path, help='Folder with the two verified Multiworld Fabric bundles')
    run(parser.parse_args().multiworld_dir)
