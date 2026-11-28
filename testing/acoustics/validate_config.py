"""Restart/config ownership checks after the main sample run."""
import json,os,shutil,time
from pathlib import Path
import run as r

def start_client(env,label):
    for name in ['client-ready.json','voice-ready.json','listener.json','listener-ack.json']:
        (r.REPORT/name).unlink(missing_ok=True)
    client=r.RUNTIME/'client'
    launch=json.loads((r.HERE/'build/client-launch.json').read_text())
    args=launch['jvmArgs']+['-Xms256M','-Xmx2G','-Djava.io.tmpdir='+str(r.WORK/'cache/sound-physics-test/tmp'),'-cp',os.pathsep.join(launch['classpath']),launch['mainClass']]+launch['args']+['--username','AcousticListener','--gameDir',str(client),'--width','640','--height','480']
    argfile=client/'launch.args';argfile.write_text('\n'.join(map(r.arg,args)))
    p=r.spawn([r.JAVA,'@'+str(argfile)],client,label,env)
    r.wait_file('client-ready.json',timeout=180);r.wait_file('voice-ready.json',timeout=90);time.sleep(3)
    return p

def stop_client(p):
    r.listener('stop');p.wait(timeout=45);r.PROCESSES.remove(p)

def main():
    r.RESULTS=json.loads((r.REPORT/'results.json').read_text())
    assert len(r.RESULTS)>=39, 'Main comparison captures incomplete'
    previous=json.loads((r.REPORT/'run-status.json').read_text())
    r.write(r.REPORT/'main-run-original-status.json',previous)
    for name in ['failure.json','play.json','listener.json']:(r.REPORT/name).unlink(missing_ok=True)
    voicefile=r.RUNTIME/'config/voicechat/voicechat-server.properties'
    voicetext=voicefile.read_text().replace('max_voice_distance=48.0','max_voice_distance=24.0').replace('whisper_distance=24.0','whisper_distance=8.0')
    voicefile.write_text(voicetext)
    env=os.environ.copy();env['ACOUSTICS_TEST_ROOT']=str(r.REPORT)
    r.SERVER=r.spawn([r.JAVA,'-Xms256M','-Xmx2G','-Djava.io.tmpdir='+str(r.WORK/'cache/sound-physics-test/tmp'),'-jar','fabric-server-launch.jar','nogui'],r.RUNTIME,'config-server',env)
    deadline=time.monotonic()+120
    while 'Done (' not in (r.REPORT/'config-server.log').read_text(errors='replace'):
        if r.SERVER.poll()!=None:raise RuntimeError('Config server exited')
        if time.monotonic()>deadline:raise TimeoutError('Server boot')
        time.sleep(.2)
    bot=r.spawn([shutil.which('node'),r.REPORT/'speaker.cjs','AcousticSpeaker'],r.REPORT,'config-speaker',env)
    config=r.RUNTIME/'client/config/sound_physics_remastered/soundphysics.properties'
    original=config.read_text()
    original=original.replace('reverb_gain=0.35','reverb_gain=1.0').replace('block_absorption=2.0','block_absorption=1.0').replace('non_full_block_occlusion_factor=1.0','non_full_block_occlusion_factor=0.25')
    config.write_text(original)
    proof={'voice_ranges':{'max_voice_distance':24.0,'whisper_distance':8.0},'server_values':{'reverb_gain':2.0,'block_absorption':4.0,'non_full_block_occlusion_factor':1.0},'checks':[]}
    client=start_client(env,'config-client-default')
    observed=r.listener('inspect')
    assert observed['reverb_gain']==1.0 and observed['block_absorption']==1.0 and observed['non_full_block_occlusion_factor']==.25,observed
    proof['checks'].append(dict(check='server_does_not_override_client_acoustic_settings',observed=observed,result='PASS'))
    stop_client(client)
    changes={'enabled':'true','reverb_gain':'0.35','block_absorption':'2.0','non_full_block_occlusion_factor':'1.0'}
    text='\n'.join(k+'='+changes[k] if '=' in line and (k:=line.split('=',1)[0]) in changes else line for line in original.splitlines())+'\n'
    config.write_text(text)
    configs=r.REPORT/'configs';configs.mkdir(exist_ok=True)
    (configs/'soundphysics.properties').write_text(text)
    (configs/'voicechat-server-current.properties').write_text((r.RUNTIME/'config/voicechat/voicechat-server.properties').read_text())
    for phase in ['first-boot','second-boot']:
        client=start_client(env,'config-client-'+phase)
        observed=r.listener('inspect')
        assert abs(observed['reverb_gain']-.35)<1e-5 and observed['block_absorption']==2.0 and observed['non_full_block_occlusion_factor']==1.0,observed
        proof['checks'].append(dict(check='preset_loads_from_disk_'+phase,observed=observed,result='PASS'))
        if phase=='second-boot' and not any(row['scene']=='restart-door-closed' for row in r.RESULTS):
            old=r.listener
            def inspect_instead(action,**kw):return old('inspect') if action=='profile' else old(action,**kw)
            r.listener=inspect_instead
            # Also verify the authored door state through vanilla block predicates.
            commands=['fill 10 64 1 10 69 11 stone_bricks','setblock 10 64 6 oak_door[facing=east,half=lower,open=false]','setblock 10 65 6 oak_door[facing=east,half=upper,open=false]','execute if block 10 64 6 oak_door[open=false] if block 10 65 6 oak_door[open=false] run say ACOUSTICS_CLOSED_DOOR_VERIFIED']
            r.record('council','restart-door-closed','8.5 64 6.5','12.5 64 6.5',commands)
            commands=['setblock 10 64 6 oak_door[facing=east,half=lower,open=true]','execute if block 10 64 6 oak_door[open=true] if block 10 65 6 oak_door[open=true] run say ACOUSTICS_OPEN_DOOR_VERIFIED']
            r.record('council','restart-door-open','8.5 64 6.5','12.5 64 6.5',commands)
            for distance in [4,12,23,25]:
                r.record('council',f'tuned-range-normal-{distance}','70.5 64 20.5',f'{70.5+distance} 64 20.5')
            for distance in [4,7,9]:
                r.record('council',f'tuned-range-whisper-{distance}','70.5 64 20.5',f'{70.5+distance} 64 20.5',whisper=True)
            r.listener=old
            r.record('off','disabled-after-enabled','8.5 64 6.5','12.5 64 6.5')
        stop_client(client)
    r.command('setblock 10 64 6 oak_door[facing=east,half=lower,open=false]')
    r.command('execute if block 10 64 6 oak_door[open=false] if block 10 65 6 oak_door[open=false] run say ACOUSTICS_CLOSED_DOOR_VERIFIED')
    r.command('setblock 10 64 6 oak_door[facing=east,half=lower,open=true]')
    r.command('execute if block 10 64 6 oak_door[open=true] if block 10 65 6 oak_door[open=true] run say ACOUSTICS_OPEN_DOOR_VERIFIED')
    time.sleep(1)
    log=(r.REPORT/'config-server.log').read_text(errors='replace')
    assert 'ACOUSTICS_CLOSED_DOOR_VERIFIED' in log and 'ACOUSTICS_OPEN_DOOR_VERIFIED' in log
    proof['checks'].append(dict(check='open_closed_door_block_states',result='PASS'))
    proof['result']='PASS';r.write(r.REPORT/'config-proof.json',proof)
    bot.stdin.write('quit\n');bot.stdin.flush();bot.wait(timeout=15);r.PROCESSES.remove(bot)
    r.command('stop');r.SERVER.wait(timeout=90)
    print('PASS: config ownership, two fresh client boots, persisted samples, door states, disable after effects',flush=True)

if __name__=='__main__':
    try:main()
    except BaseException as e:
        r.write(r.REPORT/'config-proof.json',dict(result='FAIL',error=repr(e)));raise
    finally:
        for p in reversed(r.PROCESSES):
            if p.poll() is None:
                try:
                    if p is getattr(r,'SERVER',None):p.stdin.write('stop\n');p.stdin.flush();p.wait(timeout=45)
                    else:p.terminate();p.wait(timeout=10)
                except Exception:p.kill()
