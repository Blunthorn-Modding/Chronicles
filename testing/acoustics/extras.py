"""Corner and door-transition samples using the persisted 24/8 candidate setup."""
import json,os,shutil,threading,time
import run as r
from validate_config import start_client,stop_client

def main():
    r.RESULTS=json.loads((r.REPORT/'results.json').read_text())
    assert json.loads((r.REPORT/'config-proof.json').read_text())['result']=='PASS'
    for name in ['failure.json','play.json','listener.json']:(r.REPORT/name).unlink(missing_ok=True)
    env=os.environ.copy();env['ACOUSTICS_TEST_ROOT']=str(r.REPORT)
    r.SERVER=r.spawn([r.JAVA,'-Xms256M','-Xmx2G','-Djava.io.tmpdir='+str(r.WORK/'cache/sound-physics-test/tmp'),'-jar','fabric-server-launch.jar','nogui'],r.RUNTIME,'extras-server',env)
    deadline=time.monotonic()+120
    while 'Done (' not in (r.REPORT/'extras-server.log').read_text(errors='replace'):
        if r.SERVER.poll()!=None:raise RuntimeError('Extras server exited')
        if time.monotonic()>deadline:raise TimeoutError('Server boot')
        time.sleep(.2)
    bot=r.spawn([shutil.which('node'),r.REPORT/'speaker.cjs','AcousticSpeaker'],r.REPORT,'extras-speaker',env)
    client=start_client(env,'extras-client')
    for command in ['fill 130 63 0 150 63 20 stone','fill 130 64 0 150 70 20 stone_bricks outline','fill 134 64 1 149 69 16 stone_bricks']:
        r.command(command)
    time.sleep(3)
    for profile in ['off','default','council']:
        if any(row['profile']==profile and row['scene']=='corner-corridor' for row in r.RESULTS):continue
        r.record(profile,'corner-corridor','131.5 64 12.5','139.5 64 18.5')
    for profile in ['default','council']:
        if any(row['profile']==profile and row['scene']=='door-opens-during-speech' for row in r.RESULTS):continue
        for command in ['fill 10 64 1 10 69 11 stone_bricks','setblock 10 64 6 oak_door[facing=east,half=lower,open=false]','setblock 10 65 6 oak_door[facing=east,half=upper,open=false]']:
            r.command(command)
        timer=threading.Timer(5.5,r.command,args=['setblock 10 64 6 oak_door[facing=east,half=lower,open=true]'])
        timer.start()
        row=r.record(profile,'door-opens-during-speech','8.5 64 6.5','12.5 64 6.5')
        timer.join();row['transition']='Door opens approximately 3 seconds into speech';r.write(r.REPORT/'results.json',r.RESULTS)
    for closed in [True,False]:
        state=str(not closed).lower()
        commands=[f'setblock 10 64 6 oak_door[facing=east,half=lower,open={state}]',f'setblock 10 65 6 oak_door[facing=east,half=upper,open={state}]']
        r.record('council','tuned-whisper-door-'+('closed' if closed else 'open'),'8.5 64 6.5','12.5 64 6.5',commands,whisper=True)
    stop_client(client)
    bot.stdin.write('quit\n');bot.stdin.flush();bot.wait(timeout=15);r.PROCESSES.remove(bot)
    r.command('stop');r.SERVER.wait(timeout=90)
    r.write(r.REPORT/'extras-proof.json',dict(result='PASS',scenes=['corner-corridor','door-opens-during-speech','tuned-whisper-door-closed','tuned-whisper-door-open']))
    print('PASS: corner, changing door, whisper-room samples',flush=True)

if __name__=='__main__':
    try:main()
    except BaseException as e:
        r.write(r.REPORT/'extras-proof.json',dict(result='FAIL',error=repr(e)));raise
    finally:
        for p in reversed(r.PROCESSES):
            if p.poll() is None:
                try:
                    if p is getattr(r,'SERVER',None):p.stdin.write('stop\n');p.stdin.flush();p.wait(timeout=45)
                    else:p.terminate();p.wait(timeout=10)
                except Exception:p.kill()
