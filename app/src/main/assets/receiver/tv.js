(function(){
'use strict';
var $=function(id){return document.getElementById(id);};
var texts={
 start:['الإعداد الأول','First connection'],phone:['اربط موبايلك','Connect your phone'],network:['افتح دكتور ريموت على الموبايل واختار الاتصال ثم Samsung / LG وابدأ جلسة. اكتب عنوان IP الظاهر هناك.','On your phone, choose Connect → Samsung / LG → Start session. Enter the IP address shown there.'],
 next:['متابعة','Continue'],pair:['الربط بالموبايل','Phone pairing'],scan:['امسح الرمز بالموبايل','Scan to connect'],steps:['من تطبيق دكتور ريموت على الموبايل، اضغط «مسح QR من التلفزيون» ووجّه الكاميرا للرمز.','In Dr Remote on your phone, choose Scan TV QR and point the camera here.'],
 or:['أو أدخل كود الموبايل المكوّن من ٦ أرقام','Or enter the six-digit phone PIN'],join:['اتصال','Connect'],change:['تغيير عنوان الموبايل','Change phone address'],
 ready:['متصل بالموبايل','Connected'],local:['ملفاتي على التلفزيون','Saved on this TV'],empty:['الملفات اللي بتحفظها من الموبايل هتظهر هنا.','Files saved from your phone will appear here.'],
 play:['عرض','Open'],save:['حفظ','Save'],leave:['فصل','Disconnect'],back:['رجوع','Back'],send:['إرسال','Send'],del:['حذف','Delete'],confirm:['تأكيد الحذف','Confirm delete'],
 wait:['في انتظار الربط','Pairing'],connected:['متصل','Connected'],offline:['غير متصل','Offline'],waiting:['جاهز للاستقبال','Ready to receive'],choose:['اختار ملف أو شارك شاشة الموبايل من التطبيق.','Choose a file or mirror your screen from the phone.'],
 ended:['انتهت الجلسة','Session ended'],restart:['ابدأ جلسة جديدة على الموبايل ثم أعد الاتصال.','Start a session on your phone, then reconnect.'],again:['إعادة الاتصال','Reconnect'],
 error:['تعذّر الاتصال. تأكد إن الجهازين على نفس الشبكة وإن الجلسة شغّالة.','Cannot connect. Check the address, Wi-Fi and phone session.'],
 wrong:['راجع الكود أو ابدأ جلسة جديدة.','Check the PIN or start a new session.'],scanReady:['QR أو كود الربط','QR or PIN'],invalid:['اكتب عنوان IP محلي صحيح','Enter a valid private IP address'],
 failed:['التلفزيون لم يشغّل هذا التنسيق. جرّب ملف MP4.','This format did not play. Try MP4.'],press:['اضغط OK للتشغيل','Press OK to play'],
 saved:['تم الحفظ داخل التطبيق','Saved in Dr Remote'],sent:['تم الإرسال للموبايل','Sent to phone'],io:['تعذّر النقل. راجع المساحة والاتصال.','Transfer failed. Check storage and connection.'],
 receive:['اختار استقبال ملف من الشاشة على الموبايل أولًا.','First choose Receive a file from TV on your phone.'],pick:['اختار إرسال بجوار أحد الملفات المحفوظة','Select Send next to a saved file'],
 loading:['جارٍ الاتصال…','Connecting…'],private:['شبكة خاصة فقط  ·  HTTP غير مشفّر','Private network only  ·  Unencrypted HTTP'],issue:['تعذّر فتح التخزين المحلي','Local storage unavailable'],live:['بث مباشر','Live']
};
function read(key){try{return localStorage.getItem(key)||'';}catch(e){return '';}}
function save(key,val){try{localStorage.setItem(key,val);}catch(e){}}
var lang=read('lang')==='en'?1:0,origin='',base='',seq=0,epoch=0,offer=null,ready=false,db=null,mode='',stage=false,objectURL='',timer,restore,paired=false,canStore=true;
function t(k){return texts[k][lang];}
function msg(k){$('msg').textContent=k?t(k):'';}
function locale(){
 document.documentElement.dir=lang?'ltr':'rtl';document.documentElement.lang=lang?'en':'ar';
 $('lang').textContent=lang?'العربية':'English';
 var items=document.querySelectorAll('[data-i]');for(var i=0;i<items.length;i++)items[i].textContent=t(items[i].getAttribute('data-i'));
 $('state').textContent=t(paired?'connected':mode==='pair'?'wait':'offline');
 $('site').textContent=origin||t('private');$('clock').textContent=t('scanReady');
 if(!offer){$('name').textContent=t('waiting');$('note').textContent=t('choose');}
}
$('lang').onclick=function(){lang=1-lang;save('lang',lang?'en':'ar');locale();msg();list();};
function page(name,focus){
 mode=name;['address','pair','room','ended'].forEach(function(n){$(n).hidden=n!==name;});
 msg();locale();if(focus)$(focus).focus();
}
function req(method,path,data,done,binary,progress){
 var n=epoch,x=new XMLHttpRequest(),fired=false;
 function finish(ok){if(!fired&&n===epoch){fired=true;done(ok,ok?(binary?x.response:x.responseText):null,x.status);}}
 try{x.open(method,path,true);x.timeout=binary||progress?120000:8500;
 if(binary)x.responseType='blob';
 if(progress)(binary?x:x.upload).onprogress=function(ev){if(ev.lengthComputable)progress(100*ev.loaded/ev.total);};
 x.onload=function(){finish(x.status===200||x.status===206);};x.onerror=x.ontimeout=function(){finish(false);};x.send(data);
 }catch(e){finish(false);}
}
function numeric(s){return s.replace(/[٠-٩]/g,function(c){return c.charCodeAt(0)-1632;});}
function address(raw){
 var ip=numeric(raw.trim()).replace(/^http:\/\//,'').replace(/\/$/,'').replace(/:48339$/,'');
 var a=ip.split('.');if(a.length!==4||a.some(function(v){return !/^(0|[1-9][0-9]{0,2})$/.test(v)||+v>255;}))return '';
 if(!(a[0]==='10'||(a[0]==='192'&&a[1]==='168')||(a[0]==='172'&&+a[1]>=16&&+a[1]<=31)))return '';
 return 'http://'+ip+':48339';
}
function edit(){epoch++;origin='';page('address','ip');}
function link(url){
 if(!url){msg('invalid');return;}
 var gen=++epoch;origin=url;msg('loading');
 req('GET',origin+'/challenge',null,function(ok,id){
  if(!ok||!/^[a-f0-9]{32}$/.test(id)){edit();msg(ok?'restart':'error');return;}
  save('phone',url);$('ip').value=url.split('/')[2].split(':')[0];$('code').src=origin+'/qr/'+id;$('pin').value='';
  page('pair','join');
  function watch(){
   if(paired||epoch!==gen)return;
   req('GET',origin+'/claim/'+id,null,function(ok,token){
    if(paired||epoch!==gen)return;
    if(!ok||token==='expired'){edit();msg(ok?'restart':'error');return;}
    if(token==='waiting')setTimeout(watch,800);else enter(token);
   });
  }
  setTimeout(watch,800);
 });
}
$('open').onsubmit=function(e){e.preventDefault();link(address($('ip').value));};
$('change').onclick=edit;
$('login').onsubmit=function(e){
 e.preventDefault();var pin=numeric($('pin').value);
 if(!/^\d{6}$/.test(pin)){msg('wrong');$('pin').focus();return;}
 req('POST',origin+'/join',pin,function(ok,token){if(ok)enter(token);else msg('wrong');});
};
function enter(token){
 $('save').disabled=false;if(paired||!token||!/^[a-f0-9-]{36}$/.test(token))return;
 epoch++;paired=true;base=origin+'/'+token+'/';seq=0;ready=false;offer=null;
 $('pin').value='';$('save').hidden=$('play').hidden=true;
 page('room','leave');list();poll(0);
}
function finish(){
 epoch++;paired=false;offer=null;ready=false;base='';closeStage();$('bar').hidden=true;page('ended','reload');
}
$('leave').onclick=function(){req('POST',base+'leave','',function(){});finish();};
$('reload').onclick=function(){link(origin);};
function poll(errors){
 if(!paired)return;
 var gen=epoch;
 req('GET',base+'events/'+seq,null,function(ok,data,status){
  if(!ok){if(status===403||errors>=3){finish();return;}
   setTimeout(function(){if(gen===epoch)poll(errors+1);},1000);return;}
  data.split('\n').forEach(function(row){
   var a=row.split(' ');if(!row||+a[0]<=seq)return;seq=+a[0];
   if(a[1]==='OFFER'){
    closeStage();offer={url:base+a[2],type:a[3],size:+a[4],name:decodeURIComponent(a[5])};
    $('name').textContent=offer.name;$('note').textContent=(offer.size/1048576).toFixed(2)+' MiB';
    $('save').hidden=!canStore||offer.size>33554432;$('play').hidden=!/^(video|audio|image)\//.test(offer.type);
    msg();($('play').hidden?($('save').hidden?$('leave'):$('save')):$('play')).focus();
   }
   if(a[1]==='LIVE')play(base+a[2]+'/stream.m3u8','video/hls');
   if(a[1]==='END')closeStage();
   if(a[1]==='READY'){ready=true;msg('pick');list();}
   if(a[1]==='KEY')command(a[2]);
  });
  if(gen===epoch)poll(0);
 });
}
var video=$('video'),picture=$('picture');
function closeStage(){
 if(!stage)return;
 stage=false;video.pause();video.removeAttribute('src');video.load();picture.removeAttribute('src');
 if(objectURL)URL.revokeObjectURL(objectURL);objectURL='';$('stage').hidden=true;$('hint').textContent='';
 if(restore&&restore.offsetWidth)restore.focus();
}
function resume(){try{var p=video.play();if(p&&p.catch)p.catch(function(){if(stage)$('hint').textContent=t('press');});}catch(e){$('hint').textContent=t('failed');}}
function play(src,type){
 closeStage();restore=document.activeElement;stage=true;$('stage').hidden=false;
 if(typeof src!=='string'){objectURL=URL.createObjectURL(src);src=objectURL;}
 picture.hidden=type.indexOf('image/')!==0;video.hidden=!picture.hidden;
 if(video.hidden)picture.src=src;else{video.src=src;resume();}
 $('exit').focus();$('exit').blur();clearTimeout(timer);$('exit').className='';
 timer=setTimeout(function(){$('exit').className='dim';},3200);
}
$('exit').onclick=closeStage;video.onplaying=function(){$('hint').textContent='';};
video.onerror=picture.onerror=function(){if(stage)$('hint').textContent=t('failed');};
$('play').onclick=function(){if(offer)play(offer.url,offer.type);};
function move(k){
 var nodes=document.querySelectorAll('button,input'),best=null,score=Infinity,active=document.activeElement,r=active.getBoundingClientRect();
 for(var i=0;i<nodes.length;i++){
  var el=nodes[i];if(el===active||!el.offsetWidth||el.disabled)continue;
  var b=el.getBoundingClientRect(),dx=b.left+b.width/2-r.left-r.width/2,dy=b.top+b.height/2-r.top-r.height/2;
  var d=k==='LEFT'?-dx:k==='RIGHT'?dx:k==='UP'?-dy:dy;
  var off=Math.abs(k==='LEFT'||k==='RIGHT'?dy:dx);
  if(d>3&&d+off*3<score){score=d+off*3;best=el;}
 }
 if(best)best.focus();
}
function command(k){
 if(k==='HOME'||k==='STOP'||k==='BACK'){if(stage)closeStage();else if(k==='HOME'||k==='STOP')$('leave').focus();else if(mode==='pair')edit();else if(mode==='room'&&document.activeElement!==$('leave'))$('leave').focus();else if(window.tizen)tizen.application.getCurrentApplication().exit();else if(window.webOS&&webOS.platformBack)webOS.platformBack();else window.close();return;}
 if(stage){
  if(video.hidden){if(k==='OK')closeStage();return;}
  try{
   if(k==='OK'||k==='PLAY'){if(video.paused)resume();else video.pause();}
   if(k==='PAUSE')video.pause();if(k==='RESUME')resume();
   if(k==='LEFT'||k==='PREV')video.currentTime=Math.max(0,video.currentTime-10);
   if(k==='RIGHT'||k==='NEXT')video.currentTime+=10;
   if(k==='MUTE')video.muted=!video.muted;
   if(k==='UP'||k==='PLUS')video.volume=Math.min(1,video.volume+.1);
   if(k==='DOWN'||k==='MINUS')video.volume=Math.max(0,video.volume-.1);
  }catch(e){}return;
 }
 if(k==='OK'){if(document.activeElement)document.activeElement.click();return;}
 if(k==='PLAY'&&offer){$('play').click();return;}
 if(/^(UP|DOWN|LEFT|RIGHT)$/.test(k))move(k);
}
document.addEventListener('keydown',function(e){
 var k={37:'LEFT',38:'UP',39:'RIGHT',40:'DOWN',13:'OK',27:'BACK',461:'BACK',10009:'BACK',415:'RESUME',19:'PAUSE',413:'STOP',417:'NEXT',412:'PREV',10252:'PLAY'}[e.keyCode];
 if(!k||(!stage&&k==='OK')||(e.target.tagName==='INPUT'&&(k==='LEFT'||k==='RIGHT')))return;
 e.preventDefault();command(k);
});
if(window.tizen&&tizen.tvinputdevice)['MediaPlay','MediaPause','MediaPlayPause','MediaStop','MediaRewind','MediaFastForward'].forEach(function(k){try{tizen.tvinputdevice.registerKey(k);}catch(e){}});

function progress(n){$('bar').hidden=false;$('bar').value=n;}
function button(parent,label,fn,cls){
 var el=document.createElement('button');el.textContent=label;el.onclick=fn;el.className=cls||'';parent.appendChild(el);return el;
}
var listing=0;function list(){
 if(!db)return;
 var area=$('files');area.textContent='';var revision=++listing;
 var query=db.transaction('media').objectStore('media').openCursor();
 query.onsuccess=function(){
  if(revision!==listing)return;var cursor=query.result;if(!cursor){$('empty').hidden=!!area.childNodes.length;return;}
  var item=cursor.value,id=cursor.key,row=document.createElement('div');row.className='file';area.appendChild(row);
  if(/^(video|audio|image)\//.test(item.type))button(row,item.name,function(){play(item.blob,item.type);},'filename');
  else{var title=document.createElement('span');title.className='filename';title.textContent=item.name;row.appendChild(title);}
  button(row,t('send'),function(){
   if(!ready){msg('receive');return;}ready=false;progress(0);
   req('POST',base+'upload',item.blob,function(ok){$('bar').hidden=true;msg(ok?'sent':'io');},false,progress);
  });
  button(row,t('del'),function(){
   var b=this;if(b.textContent!==t('confirm')){b.textContent=t('confirm');setTimeout(function(){b.textContent=t('del');},4000);return;}
   var tx=db.transaction('media','readwrite');tx.objectStore('media').delete(id);
   tx.oncomplete=function(){list();$('leave').focus();};
  });
  cursor.continue();
 };
}
function unavailable(){canStore=false;$('save').hidden=true;$('empty').removeAttribute('data-i');$('empty').textContent=t('issue');}
try{
 var open=indexedDB.open('dr-tv-v1',1);
 open.onupgradeneeded=function(){open.result.createObjectStore('media',{autoIncrement:true});};
 open.onsuccess=function(){db=open.result;list();};open.onerror=unavailable;
}catch(e){unavailable();}
$('save').onclick=function(){
 if(!offer||!db||offer.size>33554432){msg('issue');return;}
 var saved=offer;$('save').disabled=true;progress(0);
 req('GET',saved.url,null,function(ok,blob){
  $('bar').hidden=true;$('save').disabled=false;
  if(!ok||blob.size!==saved.size){msg('io');return;}
  try{
   var tx=db.transaction('media','readwrite');
   tx.objectStore('media').add({name:saved.name,type:saved.type,blob:blob});
   tx.oncomplete=function(){msg('saved');list();$('save').focus();};
   tx.onabort=function(){msg('io');};
  }catch(e){msg('io');}
 },true,progress);
};
var previous=address(read('phone'));
if(location.protocol==='http:'&&location.port==='48339')previous=location.protocol+'//'+location.host;
page('address','ip');
if(previous){$('ip').value=previous.split('/')[2].split(':')[0];link(previous);}
}());
