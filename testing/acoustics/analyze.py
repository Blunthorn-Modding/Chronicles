"""Independent PCM/artifact and behavioral checks for the recorded comparison."""
import array,hashlib,json,math,sys,wave
from pathlib import Path
HERE=Path(__file__).resolve().parent
WORK=HERE.parents[2]
REPORT=WORK/'reports/last-council-acoustics-20261105'
sys.path.insert(0,str(WORK/'tools/map-audit-deps'))
import numpy as np

def main():
    rows=json.loads((REPORT/'results.json').read_text())
    assert len(rows)>=56, 'Expected base, persistence, range and supplemental captures'
    assert len({row['file'] for row in rows})==len(rows),'Duplicate capture filenames'
    index={(r['profile'],r['scene']):r for r in rows}
    checks=[]
    for row in rows:
        path=REPORT/row['file']
        assert hashlib.sha256(path.read_bytes()).hexdigest()==row['sha256'],path
        with wave.open(str(path),'rb') as w:
            assert (w.getframerate(),w.getnchannels(),w.getsampwidth())==(48000,2,2)
            samples=np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').reshape(-1,2).astype(np.float64)
        assert not row['capture']['truncated'] and row['peak']<32767
        assert samples.shape[0]>48000
        if row['rms']>3:
            mono=samples.mean(axis=1)
            spectrum=np.abs(np.fft.rfft(mono))**2
            hz=np.fft.rfftfreq(len(mono),1/48000)
            low=spectrum[(hz>=200)&(hz<1000)].sum()
            high=spectrum[(hz>=2000)&(hz<8000)].sum()
            row['high_to_low_band_db']=10*math.log10(max(high,1e-30)/max(low,1e-30))
        else:row['high_to_low_band_db']=None
    def get(p,s):return index[p,s]
    def check(name,value,expected=True):
        assert value==expected,name
        checks.append(dict(check=name,result='PASS'))
    check('reference speech present',get('off','same-room')['rms']>50)
    check('candidate open versus closed door differs by >6dB',get('council','door-open')['dbfs']-get('council','door-closed')['dbfs']>6)
    check('candidate one-block wall quieter than default by >5dB',get('default','stone-wall-1')['dbfs']-get('council','stone-wall-1')['dbfs']>5)
    check('candidate same-room retains reference level within 3dB',abs(get('council','same-room')['dbfs']-get('off','same-room')['dbfs'])<3)
    check('two-block wall quieter than one-block wall',get('council','stone-wall-2')['dbfs']<get('council','stone-wall-1')['dbfs']-6)
    check('default 48-block normal voice inaudible at 49',get('council','outdoors-normal-49')['dbfs']<-80)
    check('default 24-block whisper inaudible at 25',get('council','outdoors-whisper-25')['dbfs']<-80)
    check('tuned 24-block normal voice inaudible at 25',get('council','tuned-range-normal-25')['dbfs']<-80)
    check('tuned 8-block whisper inaudible at 9',get('council','tuned-range-whisper-9')['dbfs']<-80)
    check('turning effects off restores reference voice',abs(get('off','disabled-after-enabled')['dbfs']-get('off','door-open')['dbfs'])<1)
    for profile in ['default','council']:
        row=get(profile,'hall-three-speakers')
        check(profile+' three simultaneous senders',row['sender']['senders']==3)
        check(profile+' three sources received',row['capture']['observations']['received_frames']>900)
    for proof in ['config-proof.json','extras-proof.json']:
        check(proof,json.loads((REPORT/proof).read_text())['result']=='PASS')
    original_status=json.loads((REPORT/'main-run-original-status.json').read_text())
    report=dict(result='PASS',samples=len(rows),meaning='Technical capture, PCM artifact and config checks passed; human intelligibility remains unreviewed',checks=checks,route='Windows SAPI generated speech -> SVC AudioSender normal player microphone routing -> UDP/Opus -> native Minecraft SVC listener -> Sound Physics Remastered -> private OpenAL Soft loopback',limitations=['One native Minecraft listener with simulated player microphones; three simultaneous sources is a small lab test, not a full palace group benchmark.','Whisper samples use the same generated normal speech with whisper routing; they are not human whispered performances.','Generic test rooms and corridor; final palace materials/layout and human intelligibility need review.','Use each scene\'s Off baseline; listener orientation differs between some scenes and whole-clip RMS includes short variable silences.','Timing measures the whole SVC OpenAL write, including SPR; it is not server CPU or game frame time.','OpenAL exposes no readable attached-filter handle; earlier filter query errors were discarded. Frequency-band measurements come from actual WAV output.'],harness_notes=['Initial onboarding migration produced silence; discarded probe retained separately.','All 39 main recordings completed, but the first harness wrongly expected a shutdown acknowledgment from an already stopped native client; corrected.','An initial follow-up bot held its stdin event loop open after disconnect; corrected and config proof rerun with clean shutdown.'],original_main_runner_status=original_status)
    (REPORT/'results.json').write_text(json.dumps(rows,indent=2))
    (REPORT/'run-status.json').write_text(json.dumps(report,indent=2))
    print(f'PASS: {len(rows)} verified WAV files; {len(checks)} behavioral/config checks')
    for profile in ['off','default','council']:
        row=get(profile,'stone-wall-1');print(profile,'wall dBFS',round(row['dbfs'],2),'HF/low',round(row['high_to_low_band_db'],2))

if __name__=='__main__':main()
