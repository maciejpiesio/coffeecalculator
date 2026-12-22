"""Original Dial sound palette. Run with Python 3, numpy, scipy. No external samples."""
import numpy as np, json, pathlib, wave
from scipy.signal import butter,sosfilt
root=pathlib.Path(__file__).resolve().parent
(root/'audio').mkdir(exist_ok=True)
sr=48000
rng=np.random.default_rng(20261222)
# modal resonators: partial frequency, relative energy, decay multiplier
modes={
'detent':[(1,1,1),(1.65,.45,.65),(2.62,.23,.42),(3.86,.11,.4)],
'wood':[(1,1,1),(2.04,.28,.66),(3.11,.12,.43),(4.33,.05,.35)],
'cup':[(1,1,1),(2.009,.18,.72),(2.72,.092,.48),(4.17,.046,.33),(1.004,.16,.9)]}
def hit(t,f,tau,mat):
    out=np.zeros(len(t))
    for k,a,d in modes[mat]:
        out+=a*np.sin(2*np.pi*f*k*t)*np.exp(-t/(tau*d))
    noise=sosfilt(butter(2,[750,4550],fs=sr,btype='bandpass',output='sos'),rng.normal(size=len(t)))
    return (out+noise*np.exp(-t/.0026)*{'wood':.47,'detent':1.32,'cup':.18}[mat])*(1-np.exp(-t/{'wood':.001,'detent':.00034,'cup':.0028}[mat]))
def pcm(x): return np.rint(x*32767).astype('<i2')
def wav(path,x):
    with wave.open(str(path),'wb') as w:
        w.setparams((1,2,sr,0,'NONE','NONE'));w.writeframes(pcm(x).tobytes())
def silence(ms):return np.zeros(ms*48)
assets=[];sounds={}
def cue(key,desc,ms,peak,android,web,*notes):
    x=silence(ms)
    for start,f,decay,g,mat in notes:
        i=start*48;x[i:]+=g*hit(np.arange(len(x)-i)/sr,f,decay/1000,mat)
    x=sosfilt(butter(2,155,fs=sr,btype='high',output='sos'),x)
    n=min(576,len(x)//4);x[-n:]*=np.cos(np.linspace(0,np.pi/2,n))**2
    x*=10**(peak/20)/max(abs(x));x[0]=x[-1]=0
    sounds[key]=x;name='dial_'+key+'.wav';wav(root/'audio'/name,x)
    assets.append(dict(event=key,label=desc,file=name,group='timer' if key in ['step','finish'] else 'ui',durationMs=ms,peakDbFS=peak,androidHaptic=android,webVibrationMs=web))
cue('tick','Ząbek pokrętła',26,-21,'SegmentFrequentTick',[],(0,1280,4,.9,'detent'),(4,745,3,.38,'wood'))
cue('mark','Pełna podziałka',43,-18,'SegmentTick',[],(0,966,7,1,'detent'),(6,645,7,.55,'wood'))
cue('select','Zmiana trybu',62,-19,'SegmentTick',[9],(0,725,11,1,'wood'),(9,1088,7,.28,'detent'))
cue('on','Włącz lub dodaj do ulubionych',94,-18,'ToggleOn',[12],(0,622.25,10,.75,'wood'),(29,932.33,13,1,'wood'))
cue('off','Wyłącz lub usuń z ulubionych',86,-19,'ToggleOff',[9],(0,932.33,9,.62,'wood'),(24,622.25,13,1,'wood'))
cue('save','Zapis potwierdzony',230,-16,'Confirm',[13,42,18],(0,622.25,18,.8,'wood'),(56,932.33,34,1,'cup'))
cue('reject','Odrzucona akcja',152,-17,'Reject',[16,38,16],(0,466.16,15,1,'wood'),(65,415.3,17,.83,'wood'))
cue('start','Start parzenia',305,-14,'Confirm',[24],(0,622.25,32,.92,'wood'),(76,830.61,46,1,'cup'))
cue('pause','Pauza',135,-17,'ToggleOff',[12],(0,698.46,15,.7,'wood'),(40,466.16,19,1,'wood'))
cue('resume','Wznowienie',150,-16,'ToggleOn',[16],(0,466.16,17,.72,'wood'),(43,698.46,23,1,'wood'))
cue('step','Kolejny etap',340,-11,'timer',[42],(0,932.33,65,1,'cup'),(2,1396.91,39,.2,'cup'),(0,573,12,.32,'wood'))
cue('finish','Gotowe',760,-10,'timer',[48,95,72],(0,932.33,68,.8,'cup'),(143,1244.51,76,.72,'cup'),(290,622.25,96,1,'cup'),(290,932.33,70,.23,'cup'))
manifest=dict(version=1,sampleRate=sr,encoding='PCM_S16LE',channels=1,events=assets,
timerPatterns=dict(phone=dict(step=[0,42],finish=[0,48,95,72]),wear=dict(step=[0,32],finish=[0,38,105,52])),preview=[])
mix=silence(250)
for key in sounds:
    manifest['preview'].append(dict(event=key,atMs=len(mix)//48))
    if key=='tick':mix=np.concatenate([mix]+[np.r_[sounds[key],silence(99)] for _ in range(4)])
    else:mix=np.r_[mix,sounds[key]]
    mix=np.r_[mix,silence(615 if key in ['reject','resume','step'] else 425)]
wav(root/'preview.wav',mix*10**(7/20))
(root/'feedback.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
print(manifest['preview'])
