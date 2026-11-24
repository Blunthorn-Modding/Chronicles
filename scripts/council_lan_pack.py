"""Build portable Council LAN-review packs from a stopped, disposable review world."""
from __future__ import annotations

import gzip
import hashlib
import io
import json
from pathlib import Path
import zipfile

import client_defaults
import council_review
import scenario_authoring as safe
import workspace as w

WORLD = 'Chronicle-Council-Review'
WORLD_MAP_FILES = {
    'authoring.json', 'map-assignments.json', 'scenario-selection.json',
    'managed-blocks.json', 'player-roles.json', 'player-roles.yaml',
    'player-roles.yaml.initialized', 'encounter-authoring.json',
    'encounter-authoring.initialized', 'region-access.json', 'region-access.initialized',
    'voice-rooms.json', 'voice-rooms.initialized',
}
TERRAIN = {'region', 'entities', 'poi', 'DIM-1', 'DIM1', 'data', 'datapacks'}


def encoded(value):
    return (json.dumps(value, indent=2, ensure_ascii=False) + '\n').encode('utf-8')


def level_data(raw):
    # Reuse the workspace's installed NBT tool; no Minecraft binaries are bundled.
    import sys
    sys.path.insert(0, str(w.TOOLS / 'map-audit-deps'))
    try:
        import nbtlib
    finally:
        sys.path.pop(0)
    level = nbtlib.File.parse(io.BytesIO(gzip.decompress(raw)))
    data = level['Data']
    if int(data['DataVersion']) != 4556:
        raise RuntimeError('Expected the reviewed Minecraft 1.21.10 world')
    data.pop('Player', None)
    data['LevelName'] = nbtlib.String('Chronicle - Council review (e4mc)')
    data['allowCommands'] = nbtlib.Byte(1)
    data['GameType'] = nbtlib.Int(0)
    data['Difficulty'] = nbtlib.Byte(2)
    data['DifficultyLocked'] = nbtlib.Byte(0)
    buffer = io.BytesIO()
    level.write(buffer)
    return gzip.compress(buffer.getvalue(), mtime=0)


def snapshot(root):
    """Preserve map/authoring, reset only the exported fixture's live progress."""
    w.check_stopped(root)
    source = root / 'world'
    files = {}
    for p in sorted(source.rglob('*')):
        if p.is_symlink() or p.is_junction():
            raise RuntimeError('World contains a link or junction')
        if not p.is_file():
            continue
        rel = p.relative_to(source)
        if p.name in {'session.lock', 'level.dat_old'} or p.suffix in {'.bak', '.lock'}:
            continue
        if rel.parts[0] in TERRAIN or (rel.parts[0] == 'chronicle' and len(rel.parts) == 2 and p.name in WORLD_MAP_FILES):
            files[rel.as_posix()] = safe.regular(p).read_bytes()
    files['level.dat'] = level_data(safe.regular(source / 'level.dat').read_bytes())
    council = source / 'chronicle/last-council'
    # The replay fixture starts with the host office and an empty House roster.
    files['chronicle/last-council/chancellor.json'] = safe.regular(council / 'chancellor.json').read_bytes()
    files['chronicle/last-council/roster.json'] = encoded({'schema': 1, 'revision': 0, 'assignments': {}})
    # A ceremony binding is map authoring, unlike the private treaties journal.
    if (council / 'treaty-lecterns.json').exists():
        files['chronicle/last-council/treaty-lecterns.json'] = safe.regular(council / 'treaty-lecterns.json').read_bytes()
    document = json.loads(safe.regular(council / 'proceedings.json').read_text(encoding='utf-8'))
    proceedings = review_proceedings(document)
    proceedings['state']['motions'] = {}
    files['chronicle/last-council/proceedings.json'] = encoded(proceedings)
    return files


def review_proceedings(document):
    """Reset the exported fixture, accepting each supported on-disk schema."""
    schema = document['schemaVersion']
    if schema not in (1, 2, 3, 4, 5, 6):
        raise RuntimeError('Unsupported Council proceedings schema')
    state = document['state']
    rounds = {} if schema == 1 else state['succession']['rounds']
    regency_motions = {state['attempts'][identity]['motion'] for identity in rounds}
    motions = {}
    for identity, motion in state['motions'].items():
        if not motion['hostPrepared'] or identity in regency_motions or motion.get('reinstatement') is not None:
            continue
        clean = dict(motion, sponsors=[], status='AGENDA', ballots=[], notes=[], foreign=motion.get('foreign'), reinstatement=None)
        motions[identity] = clean
    return {
        'schemaVersion': 6,
        'state': {'revision': 0, 'meeting': 0, 'phase': 'BETWEEN',
                  'votingRegion': state['votingRegion'], 'lecterns': state['lecterns'],
                  'motions': motions, 'attempts': {}, 'activeBallot': None,
                  'pending': None, 'calls': {}, 'deferredAt': {},
                  'succession': {'stage': 'NOT_STARTED', 'initial': [], 'remaining': [],
                                 'crowned': '', 'rounds': {}, 'withdrawals': [], 'end': None}},
    }


def instructions(version, *, voice=False):
    voice_notes = '''Simple Voice Chat is included as an optional external mod. In Regions >
Choose subtypes, enable Voice room to create its private group automatically.
Players join on entry and return to proximity voice on exit. No separate group
creation or group ID is needed. Disable the subtype before changing its bounds.
Voice diagnostics are under Debug. A missing/unavailable voice service must be
fixed before relying on room privacy. Both players need working voice clients.
Simple Voice Chat needs its own working UDP connection; the e4mc game address
alone is not a tested voice relay. Follow https://modrepo.de/minecraft/voicechat/wiki/server_setup
for voice networking; ordinary Council review still works without speaking.
''' if voice else 'Simple Voice Chat is omitted for this test. Use your usual external call.\n'
    return f'''Chronicle Council review {version} - e4mc

ONE PERSON HOSTS. Everyone imports their pack as a NEW launcher instance.

HOST: Import the Host .mrpack, then Singleplayer > Chronicle - Council review
(e4mc). It includes the review platform and bound motion lectern at 0,65,4.
Press Escape > Open to LAN. Set Allow Commands to OFF for guests and choose Survival.
Open the world and send the public e4mc address from chat to your reviewer.
The world already has cheats enabled for its local host. Do not run a separate server.

PLAYER: Import the Player .mrpack. Multiplayer > Direct Connection, paste the
host's e4mc address. Do not use localhost and do not open another world.
If you received only the Host pack you can use it to join too; leave its world
unopened. Only the person actually hosting loads the bundled world.

SchinderRenge is preset as Chancellor without a house. The host can change
this before play using /chronicle council characters > Chancellor.
The host has setup permissions; joining players do not automatically become OP.
If the Chancellor is a guest, the host handles operator-only setup.

BEFORE STARTING PLAY: /chronicle editing on; open /chronicle council characters
and assign each house player an unoccupied house. The Chancellor cannot also
own a house. Assign at least two present House representatives as candidates
to test Regency.
Players join participation with /chronicle players join. Turn Editing off.
Start play with /chronicle session start. House papers issue automatically.
I = Chancellor proceedings; R = current ballot; both are rebindable.
Use the lectern to view/propose motions. Voters must be inside the Council
Region (x/z -5..5, y 64..80) when the ballot opens. Creative mode is allowed.
Later Regency ballots wait for every remaining candidate to return.

ELECTION CONTROLS: My house > Election shows remaining candidates and public
history. A participating candidate may withdraw with a public reason between
ballots, keeping their House's Council vote. An open ballot or same-meeting
void replacement blocks withdrawal. One remaining candidate still needs a
later confirmation ballot; the last withdrawal leaves the throne vacant.
The assigned Chancellor's proceedings > Election can end a contested
election unresolved with a public reason and no open ballot. This keeps
history and ordinary Council business, with no election reset/deposition.
The planning warning is Chancellor-only and does not block play. Both
panels update automatically. In Events/Flags, public completed votes,
succession results, public treaty actions and rebellion changes can update
flags through the existing trigger system; private agreements/choices do
not appear as public triggers.

HOUSE CONFLICTS: An eligible house representative can obtain a Challenge
token using /chronicle council challenge-token. Use it on the other nearby
representative and confirm a public reason. /chronicle council conflicts
opens public records and voluntary support actions; it cannot declare war.
Founders stay on their original sides. Supporting houses can change/withdraw.
Peace/Ceasefire at the treaty lectern (0,65,2) require every current house
to sign, then the assigned Chancellor sanctifies with everyone present.
Renewed hostilities use another physical declaration, preserving old records.
Game setup > Conflicts configures the Civil war label threshold; default 4.

FOREIGN AFFAIRS: While play is paused and Editing is enabled, Game setup >
Foreign realms creates named external realms. The fresh catalogue is empty.
Use the motion lectern or Chancellor's Prepare motion to select Declare
foreign war / Make peace and an eligible realm. Both require two-thirds of
the electorate captured at opening. Failed/void ballots change no diplomacy.
Conflicts > Foreign affairs shows the public record. House peace agreements
remain separate. /chronicle council recover reloads exact ballot/foreign
authority after a storage hold; it cannot choose a different outcome.

REBELLIONS: Before play, enable Editing and create an outside Point in
Locations on the platform at 7.5,65,0.5. In Regions, select council > Choose
subtypes > Region access, then Choose outside Point. Complete this before
guests enter the Region. Core refuses entry until a safe exit is configured.
During play, /chronicle council > My house > Rebellions (or /chronicle council
rebellions) shows the public factions and declare/join confirmations. Rebels
remain participants but lose their Council rights and palace access. The
Chancellor's Allow visit action grants one visit ending on exit; it restores
no vote. Reinstate Houses is a two-thirds motion. Failed/void votes change
nothing. Council recovery resumes exact saved outcomes; reopen registries
after recovery. There is no reinstatement without a Council.

The separate treaty lectern is at 0,65,2. Two or more House representatives
open it together to create an agreement, then sign the exact terms individually.
The appointed Chancellor opens the same lectern to sanctify after everyone
has signed and returned. Signatures survive leaving/reconnecting. Changed
drafts clear signatures. Private agreements and breaches remain private to
their parties and the Chancellor. Binding Council decisions use normal
motions and votes; they do not need a separate ratification phase.

LATE ARRIVAL: pause play, enable Editing, and assign an unused House to an
unassigned online player. Existing papers and historical ballots stay fixed.
Once Regency starts, late arrivals can join as voters but not new candidates.
The source catalogue is in Advanced > Game setup > Source catalogue (OP only).
Before first play, enable Editing to create/edit Houses, secrets, House goals
and knowledge rules there. Once House papers are issued, source editing is
locked for that experience; use a fresh world/import to test another cast.
Secret text offers Insert variable for Own House, Other House and the
secret's named number ranges. Each secret can be assigned only once per
experience; learned copies retain the same resolved names and numbers.
Source sample previews have been removed.
Banquet controls are in Game setup > Banquet. Join participation before an
operator gives supplies. Poisoning defaults to disabled; this review enables it.
Poison in the main hand + food or a drink in the offhand contaminates one
serving. A food stack's clean remainder returns to the main hand. Ordinary
food keeps its usual hunger requirements and nutrition. Placed cakes use a
separate block interaction and are outside this held-food path.
Symptoms start after 2 active minutes, worsen to Poison I after another 2,
and reach lethal Poison II after another 2. The critical stage also deals
half a heart per active second. An antidote fully cures every stage.
Fatal poisoning ends that character's participation and enforces Spectator.
Offline, paused and Building Mode clocks stop. Only the Chancellor can
inspect the private log (also /chronicle banquet log).
/chronicle banquet recover retries exact held inventory recovery.
Use Give supplies for issued poison, antidotes and banquet drinks.
Advanced > Loot Tables > Add item also supports Poison dose and Antidote.
Each rolled serving receives its own valid supply identity. Counts above one
use separate slots, and scheduled refills work normally.
The bundled world starts in Survival on Normal difficulty. An existing old
review world may still use Peaceful: /difficulty normal. Use Survival for
hunger and damage tests. Paused play and Building Mode hold hunger.
Private menu papers remain available through Character & houses > My house.
Copy paper lets the player request an individual physical written book.
No books are automatically given. Leave empty inventory slots for copies.
For a solo paper test, clear your Chancellor assignment before assigning
yourself a House; the same person cannot hold both roles.

This is a FRESH REVIEW COPY: session progress, cast, discoveries, ballots,
player inventories and personal cards were omitted. Terrain, map bindings,
scenario settings and Chancellor are retained. Assign the cast before play.
Use a fresh copy of the starting world for each run.

{voice_notes}
Only the host pack includes e4mc. The host's game must remain running.
e4mc opens a temporary public game connection through its relay. Share the
address with your intended reviewers. No launcher accounts, access tokens,
server operator lists or machine-specific server presets are bundled.

Minecraft 1.21.10 / Fabric {w.LOCK['loader']} / e4mc 6.2.3 (MIT).
Third-party mods are referenced using official Modrinth downloads; their
licenses remain their own. See licenses/chronicle and licenses/e4mc.
'''


def build(*, current_build=False, voice=False):
    root, meta = council_review.resolve()
    w.check_stopped(root)
    version, owned = council_review.jars()
    # resolve() verifies the stopped source and its original mod manifest. A
    # reviewed new build can reuse its authored map without replacing that source.
    if not current_build and (version != meta['version'] or any(w.digest(p) != meta['mods'].get(p.name) for p in owned)):
        raise RuntimeError('Build and source review differ')
    lock = json.loads((w.REPO / 'config/e4mc-review.lock.json').read_text(encoding='utf-8'))
    if lock['minecraft'] != w.LOCK['minecraft'] or lock['loader'] != 'fabric':
        raise RuntimeError('e4mc target differs from review')
    entry = lock['file']
    jar = w.download(entry['url'], w.CACHE / 'e4mc' / lock['versionId'] / entry['filename'], entry['hashes']['sha512'], 'sha512')
    if jar.stat().st_size != entry['size'] or w.digest(jar, 'sha1') != entry['hashes']['sha1']:
        raise RuntimeError('e4mc artifact mismatch')
    license_path = w.REPO / 'config/third-party/e4mc-LICENSE.txt'
    if w.digest(license_path) != lock['licenseSHA256']:
        raise RuntimeError('e4mc license changed')
    world = snapshot(root)
    readme = instructions(version, voice=voice).encode('utf-8')
    common = {'options.txt': w.client_options().encode('utf-8'),
              client_defaults.FANCY_PATH: (w.REPO / 'config/client/fancymenu/options.txt').read_bytes(),
              client_defaults.SERVERS_PATH: encoded({'version': 1, 'servers': []}),
              'CHRONICLE-REVIEW.txt': readme,
              'licenses/chronicle/LICENSE.txt': (w.REPO / 'LICENSE').read_bytes(),
              'licenses/chronicle/NOTICE.txt': (w.REPO / 'NOTICE').read_bytes(),
              'licenses/e4mc/LICENSE.txt': license_path.read_bytes()}
    files = [{'path': 'mods/' + m['filename'], 'hashes': {'sha1': m['sha1'], 'sha512': m['sha512']},
              'env': {'client': 'required', 'server': 'required'}, 'downloads': [m['url']], 'fileSize': m['size']}
             for m in w.LOCK['mods'] if m['slug'] == 'fabric-api' or voice and m['slug'] == 'simple-voice-chat']
    e4mc = {'path': 'mods/' + entry['filename'], 'hashes': entry['hashes'],
            'env': {'client': 'required', 'server': 'unsupported'},
            'downloads': [entry['url']], 'fileSize': entry['size']}
    result = {'result': 'PASS', 'sourceReview': str(root), 'sourceVersion': meta['version'], 'version': version,
              'e4mcVersion': lock['versionId'], 'worldFiles': len(world), 'artifacts': []}
    for kind in ('Host', 'Player'):
        index = {'formatVersion': 1, 'game': 'minecraft', 'versionId': version + '-e4mc-' + kind.lower(),
                 'name': 'Chronicle Council review - ' + kind,
                 'summary': ('Council review; optional Simple Voice Chat included; one e4mc host' if voice
                             else 'Council review; voice chat omitted; one person hosts through e4mc'),
                 'files': files + ([e4mc] if kind == 'Host' else []),
                 'dependencies': {'minecraft': w.LOCK['minecraft'], 'fabric-loader': w.LOCK['loader']}}
        target = w.WORK / 'client' / f'Chronicle-Last-Council-{version}-e4mc-{kind}.mrpack'
        overrides = dict(common)
        overrides.update({'mods/' + p.name: p.read_bytes() for p in owned})
        if kind == 'Host':
            overrides.update({'saves/' + WORLD + '/' + name: raw for name, raw in world.items()})
            for p in (root / 'config/chronicle').rglob('*.json'):
                rel = p.relative_to(root).as_posix()
                overrides[rel] = safe.regular(p).read_bytes()
        with zipfile.ZipFile(target, 'w', compression=zipfile.ZIP_DEFLATED) as z:
            z.writestr('modrinth.index.json', encoded(index))
            for name, raw in sorted(overrides.items()):
                z.writestr('overrides/' + name, raw)
        with zipfile.ZipFile(target) as z:
            if z.testzip() is not None or set(z.namelist()) != {'modrinth.index.json', *('overrides/' + name for name in overrides)}:
                raise RuntimeError('Pack archive integrity failed')
            for name, raw in overrides.items():
                if z.read('overrides/' + name) != raw:
                    raise RuntimeError('Pack payload changed')
            if kind == 'Host':
                import nbtlib
                packed = nbtlib.File.parse(io.BytesIO(gzip.decompress(z.read('overrides/saves/' + WORLD + '/level.dat'))))['Data']
                if int(packed['GameType']) != 0 or int(packed['Difficulty']) != 2:
                    raise RuntimeError('Review world must start in Survival on Normal difficulty')
            if any('voicechat' in name.lower() or 'token' in name.lower() or 'cast.json' in name for name in z.namelist()):
                raise RuntimeError('Unexpected private/runtime payload')
        result['artifacts'].append({'kind': kind, 'path': str(target), 'bytes': target.stat().st_size, 'sha256': w.digest(target)})
        print('Built:', target, flush=True)
    guide = w.WORK / 'client' / f'Chronicle-Last-Council-{version}-e4mc-README.txt'
    guide.write_bytes(readme)
    safe.atomic(w.REPORTS / 'council-e4mc-pack.json', result)
    return result


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--current-build', action='store_true', help='Use current verified jars with the unchanged stopped source map')
    parser.add_argument('--voice', action='store_true', help='Reference the locked optional Simple Voice Chat mod in both packs')
    args = parser.parse_args()
    build(current_build=args.current_build, voice=args.voice)
