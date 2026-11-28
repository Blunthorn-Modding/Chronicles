"""Disposable real SVC/SPR acoustic recordings; never touches a play world."""
import array, hashlib, html, json, math, os, shutil, socket, subprocess, sys, time, uuid, wave
from pathlib import Path
HERE=Path(__file__).resolve().parent
WORK=HERE.parents[2]
REPORT=WORK/'reports/last-council-acoustics-20261105'
RUNTIME=WORK/'test-runs/acoustics-20261105'
JAVA=WORK/'tools/java/current/bin/java.exe'
PROCESSES=[]

def write(path,data):
    path.parent.mkdir(parents=True,exist_ok=True)
    tmp=path.with_suffix(path.suffix+'.tmp')
    tmp.write_text(json.dumps(data,indent=2),encoding='utf-8')
    for attempt in range(40):
        try:
            os.replace(tmp,path)
            break
        except PermissionError:
            if attempt==39:raise
            time.sleep(.025)

def wait_file(name,id=None,timeout=90):
    deadline=time.monotonic()+timeout
    p=REPORT/name
    while time.monotonic()<deadline:
        fail=REPORT/'failure.json'
        if fail.exists():raise RuntimeError(fail.read_text())
        if p.exists():
            try:
                data=json.loads(p.read_text(encoding='utf-8-sig'))
                if id is None or data.get('id')==id:return data
            except (ValueError,OSError):pass
        for proc in PROCESSES:
            if proc.poll() is not None:raise RuntimeError(f'Child {proc.pid} exited {proc.returncode}; inspect logs')
        time.sleep(.1)
    raise TimeoutError(str(p))

def listener(action,**kw):
    id=uuid.uuid4().hex
    write(REPORT/'listener.json',dict(id=id,action=action,**kw))
    if action=='stop':return {'id':id}
    return wait_file('listener-ack.json',id)

def command(text):
    SERVER.stdin.write(text+'\n'); SERVER.stdin.flush()

def spawn(args,cwd,label,env):
    log=(REPORT/(label+'.log')).open('w',encoding='utf-8')
    p=subprocess.Popen([str(x) for x in args],cwd=cwd,env=env,stdin=subprocess.PIPE,stdout=log,stderr=subprocess.STDOUT,text=True,encoding='utf-8')
    PROCESSES.append(p)
    return p

def arg(x):return '"'+str(x).replace('\\','\\\\').replace('"','\\"')+'"'

def stage():
    REPORT.mkdir(parents=True,exist_ok=True)
    if RUNTIME.exists():raise RuntimeError('Fixture runtime already exists; preserve for investigation or remove explicitly')
    RUNTIME.mkdir(parents=True)
    (REPORT/'.acoustics-fixture').write_text('Disposable generated speech test only\n')
    for name in ['play.json','listener.json','failure.json','client-ready.json','voice-ready.json','listener-ack.json','play-finished.json','play-started.json']:
        (REPORT/name).unlink(missing_ok=True)
    if 'eula=true' not in (WORK/'server/eula.txt').read_text().splitlines():raise RuntimeError('Existing accepted EULA required')
    for name in ['fabric-server-launch.jar','fabric-server-launcher.properties','server.jar','eula.txt']:
        shutil.copy2(WORK/'server'/name,RUNTIME/name)
    shutil.copytree(WORK/'server/libraries',RUNTIME/'libraries')
    mods=RUNTIME/'mods'; mods.mkdir()
    for name in ['fabric-api-0.138.4+1.21.10.jar','voicechat-fabric-1.21.10-2.6.22.jar']:
        shutil.copy2(WORK/'server/mods'/name,mods/name)
    shutil.copy2(WORK/'cache/sound-physics-test/sound-physics-remastered-fabric-1.21.10-1.5.1.jar',mods)
    jars=list((HERE/'build/libs').glob('*.jar'))
    jar=next(x for x in jars if '-sources' not in x.name and '-dev' not in x.name)
    shutil.copy2(jar,mods/jar.name)
    (RUNTIME/'server.properties').write_text('\n'.join(['server-ip=127.0.0.1','server-port=25575','online-mode=false','white-list=false','enable-rcon=false','enable-query=false','view-distance=8','simulation-distance=3','spawn-protection=0','level-type=minecraft:flat','generate-structures=false','gamemode=creative','difficulty=peaceful','level-name=world','max-players=4','pause-when-empty-seconds=0','']))
    cfg=RUNTIME/'config/voicechat';cfg.mkdir(parents=True)
    (cfg/'voicechat-server.properties').write_text('bind_address=127.0.0.1\nport=24455\nmax_voice_distance=48.0\nwhisper_distance=24.0\nallow_recording=false\n')
    spr=RUNTIME/'config/sound_physics_remastered';spr.mkdir()
    # Deliberately differs from listener defaults, to test server/client ownership.
    (spr/'soundphysics.properties').write_text('enabled=true\nreverb_gain=2.0\nblock_absorption=4.0\nnon_full_block_occlusion_factor=1.0\n')
    shutil.copy2(REPORT/'source/hazel.wav',REPORT/'speech.wav')
    return jar

def geometry():
    for cmd in ['gamerule doDaylightCycle false','gamerule doWeatherCycle false','gamerule doMobSpawning false','time set noon','weather clear','setworldspawn 5 64 6',
    'fill -4 63 -4 120 63 30 minecraft:stone','fill 0 64 0 20 70 12 minecraft:stone_bricks outline',
    'fill 10 64 1 10 69 11 minecraft:stone_bricks',
    'fill 30 64 0 60 78 24 minecraft:stone_bricks outline',
    'tp AcousticSpeaker 8.5 64 6.5 90 0','tp AcousticListener 4.5 64 6.5 -90 0']:
        command(cmd)
    time.sleep(3)

def pcm_stats(path):
    with wave.open(str(path),'rb') as w:
        values=array.array('h',w.readframes(w.getnframes()))
        if sys.byteorder!='little':values.byteswap()
        seconds=w.getnframes()/w.getframerate()
    rms=math.sqrt(sum(x*x for x in values)/max(1,len(values)))
    return dict(seconds=seconds,rms=rms,dbfs=20*math.log10(max(rms,1e-9)/32768),peak=max(map(abs,values),default=0),sha256=hashlib.sha256(path.read_bytes()).hexdigest())

def record(profile,scene,speaker,hearer,commands=(),whisper=False,source='hazel.wav',overlap=False):
    for text in commands:command(text)
    command('tp AcousticSpeaker '+speaker+' 90 0')
    command('tp AcousticListener '+hearer+' -90 0')
    time.sleep(1.5)
    pose=listener('inspect')
    settings=listener('profile',profile=profile)
    time.sleep(.5)
    filename=f'samples/{profile}--{scene}.wav'
    listener('begin',file=filename)
    shutil.copy2(REPORT/'source'/source,REPORT/'speech.wav')
    id=uuid.uuid4().hex
    write(REPORT/'play.json',dict(id=id,whisper=whisper,overlap=overlap))
    started=wait_file('play-started.json',id)
    finished=wait_file('play-finished.json',id,timeout=45)
    time.sleep(2)
    capture=listener('end')
    stats=pcm_stats(REPORT/filename)
    row=dict(observed_pose=pose,profile=profile,scene=scene,speaker=speaker,listener=hearer,whisper=whisper,file=filename,settings=settings,sender=finished,capture=capture,**stats)
    if profile=='off' and scene=='same-room' and stats['rms']<50:raise RuntimeError('Reference speech is missing from listener capture')
    RESULTS.append(row);write(REPORT/'results.json',RESULTS)
    print(f'{profile} / {scene}: {stats["dbfs"]:.1f} dBFS peak {stats["peak"]}',flush=True)
    return row

def main():
    global SERVER,RESULTS
    RESULTS=[]
    for port,kind in [(25575,socket.SOCK_STREAM),(24455,socket.SOCK_DGRAM)]:
        with socket.socket(socket.AF_INET,kind) as probe:probe.bind(('127.0.0.1',port))
    stage()
    env=os.environ.copy();env['ACOUSTICS_TEST_ROOT']=str(REPORT);env['JAVA_HOME']=str(JAVA.parent.parent);env['GRADLE_USER_HOME']=str(WORK/'cache/gradle')
    SERVER=spawn([JAVA,'-Xms256M','-Xmx2G','-Djava.io.tmpdir='+str(WORK/'cache/sound-physics-test/tmp'),'-jar','fabric-server-launch.jar','nogui'],RUNTIME,'server',env)
    deadline=time.monotonic()+180
    while 'Done (' not in (REPORT/'server.log').read_text(encoding='utf-8',errors='replace'):
        if SERVER.poll() is not None:raise RuntimeError('Server exited')
        if time.monotonic()>deadline:raise TimeoutError('Server boot')
        time.sleep(.2)
    print('Server ready',flush=True)
    botfile=REPORT/'speaker.cjs'
    botfile.write_text("const mineflayer=require("+json.dumps(str(WORK/'Chronicles/testing/minecraft-bot/node_modules/mineflayer'))+"); const bot=mineflayer.createBot({host:'127.0.0.1',port:25575,username:process.argv[2]||'AcousticSpeaker',auth:'offline',version:'1.21.10'});bot.on('spawn',()=>console.log('SPEAKER_READY'));bot.on('error',e=>{console.error(e);process.exit(1)});bot.on('kicked',r=>{console.error(r);process.exit(1)});process.stdin.on('data',()=>{bot.quit();setTimeout(()=>process.exit(0),500)});")
    BOT=spawn([shutil.which('node'),botfile,'AcousticSpeaker'],REPORT,'speaker',env)
    SECOND=spawn([shutil.which('node'),botfile,'AcousticSecond'],REPORT,'second',env)
    THIRD=spawn([shutil.which('node'),botfile,'AcousticThird'],REPORT,'third',env)
    shutil.copy2(REPORT/'source/zira.wav',REPORT/'speech-other.wav')
    client=RUNTIME/'client';client.mkdir()
    config=client/'config/voicechat';config.mkdir(parents=True)
    (config/'voicechat-client.properties').write_text('config_version=1\nonboarding_finished=true\nvoice_chat_volume=1.0\nmuted=true\ndisabled=false\naudio_type=NORMAL\ndenoiser=false\n')
    (client/'options.txt').write_text('version:4671\nrenderDistance:8\nsimulationDistance:5\nmaxFps:30\nenableVsync:false\npauseOnLostFocus:false\ntutorialStep:none\nlang:en_us\nsoundCategory_master:0.0\n')
    launch=json.loads((HERE/'build/client-launch.json').read_text())
    args=launch['jvmArgs']+['-Xms256M','-Xmx2G','-Djava.io.tmpdir='+str(WORK/'cache/sound-physics-test/tmp'),'-cp',os.pathsep.join(launch['classpath']),launch['mainClass']]+launch['args']+['--username','AcousticListener','--gameDir',str(client),'--width','640','--height','480']
    argfile=client/'launch.args';argfile.write_text('\n'.join(map(arg,args)))
    CLIENT=spawn([JAVA,'@'+str(argfile)],client,'listener',env)
    wait_file('client-ready.json',timeout=180)
    # Voice setup occurs shortly after Minecraft login; begin() also verifies loopback is running.
    time.sleep(6)
    geometry()
    scenes=[
      ('same-room','8.5 64 6.5','4.5 64 6.5',()),
      ('stone-wall-1','8.5 64 6.5','12.5 64 6.5',('fill 10 64 1 10 69 11 stone_bricks',)),
      ('door-closed','8.5 64 6.5','12.5 64 6.5',('setblock 10 64 6 oak_door[facing=east,half=lower,open=false]','setblock 10 65 6 oak_door[facing=east,half=upper,open=false]')),
      ('door-open','8.5 64 6.5','12.5 64 6.5',('setblock 10 64 6 oak_door[facing=east,half=lower,open=true]','setblock 10 65 6 oak_door[facing=east,half=upper,open=true]')),
      ('stone-wall-2','8.5 64 6.5','13.5 64 6.5',('fill 10 64 1 11 69 11 stone_bricks',)),
      ('wood-wall','8.5 64 6.5','12.5 64 6.5',('fill 11 64 1 11 69 11 air','fill 10 64 1 10 69 11 oak_planks')),
      ('council-hall','36.5 64 12.5','48.5 64 12.5',()),
      ('outdoors-12','82.5 64 12.5','94.5 64 12.5',()),
    ]
    for profile in ['off','default','council']:
        for scene,speaker,hearer,commands in scenes:record(profile,scene,speaker,hearer,commands)
        command('fill 11 64 1 11 69 11 air');command('fill 10 64 1 10 69 11 stone_bricks')
    for distance in [4,12,23,25,32,47,49]:
        record('council',f'outdoors-normal-{distance}','70.5 64 20.5',f'{70.5+distance} 64 20.5')
        if distance<=32:record('council',f'outdoors-whisper-{distance}','70.5 64 20.5',f'{70.5+distance} 64 20.5',whisper=True)
    record('council','hall-second-voice','36.5 64 12.5','48.5 64 12.5',source='zira.wav')
    command('tp AcousticSecond 38.5 64 10.5');command('tp AcousticThird 39.5 64 14.5')
    record('default','hall-three-speakers','36.5 64 12.5','48.5 64 12.5',overlap=True)
    record('council','hall-three-speakers','36.5 64 12.5','48.5 64 12.5',overlap=True)
    write(REPORT/'run-status.json',dict(result='PASS',samples=len(RESULTS),route='SAPI -> server AudioSender microphone routing -> UDP Opus -> native SVC listener -> SPR -> OpenAL Soft loopback',limitations=['One native listener and one Mineflayer player with simulated microphone; no real microphone','Generic test rooms, not final palace','No human intelligibility rating or realistic group performance benchmark']))
    listener('stop')
    CLIENT.wait(timeout=45)
    for bot in [BOT,SECOND,THIRD]:
        bot.stdin.write('quit\n');bot.stdin.flush();bot.wait(timeout=15)
    command('stop');SERVER.wait(timeout=90)
    print('Finished. Samples: '+str(REPORT),flush=True)

if __name__=='__main__':
    try:main()
    except BaseException as e:
        print('FAILED: '+repr(e),flush=True)
        write(REPORT/'run-status.json',dict(result='FAIL',error=repr(e)))
        raise
    finally:
        for p in reversed(PROCESSES):
            if p.poll() is None:
                try:
                    if p is globals().get('SERVER'):p.stdin.write('stop\n');p.stdin.flush();p.wait(timeout=45)
                    else:p.terminate();p.wait(timeout=10)
                except Exception:p.kill()
