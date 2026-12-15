// Browser adapter for the Java server. Commands use UTF-8 Base64URL fields,
// so message text can safely contain spaces, newlines, emoji and punctuation.
const server = (() => {
  let ws, me='', emit=()=>{}, loggedIn=false, stopped=false, timer, heartbeat;
  let auth={password:'',gender:'m',mode:'LOGIN'};
  const outbox=new Map(), users=new Map(), localToServer=new Map();
  const host=new URLSearchParams(location.search).get('host')||location.hostname;
  const url=`ws://${host}:5001`;
  const enc=s=>{const b=btoa(unescape(encodeURIComponent(s)));return b.replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');};
  const dec=s=>decodeURIComponent(escape(atob(s.replace(/-/g,'+').replace(/_/g,'/').padEnd(Math.ceil(s.length/4)*4,'='))));
  const friendly=m=>({INVALID_USERNAME_OR_PASSWORD:'Wrong username or password.',USERNAME_TAKEN:'That username is already taken.'}[m]||m);
  const raw=s=>{if(ws&&ws.readyState===WebSocket.OPEN)ws.send(s);};
  const flush=()=>{for(const [id,m] of outbox)raw(`MSG ${id} ${m.target} ${enc(m.text)}`);};
  function handle(line){
    const p=line.split(' ');
    // After the first successful login, every reconnect must LOGIN (sending REGISTER again would fail with USERNAME_TAKEN)
    if(p[0]==='OK'&&p[1]==='LOGIN'){loggedIn=true;auth.mode='LOGIN';emit({type:'authOk'});emit({type:'status',online:true});raw('LIST');raw('HISTORY');flush();}
    else if(p[0]==='USERS'){
      users.clear();(p[1]||'').split(',').filter(Boolean).forEach(x=>{const a=x.split(':');const name=dec(a[0]);if(name!==me)users.set(name,{name,online:a[1]==='online',gender:a[2]||'m'});});
      emit({type:'users',users:[...users.values()]});
    } else if(p[0]==='PRESENCE'){
      const name=dec(p[1]);if(name!==me){const u=users.get(name)||{name,gender:'m'};u.online=p[2]==='online';users.set(name,u);emit({type:'users',users:[...users.values()]});}
    } else if(p[0]==='GROUP'){
      const name=dec(p[1]),members=dec(p[2]).split(',').filter(Boolean);
      emit({type:'group',name,members});
    } else if(p[0]==='MSG' || p[0]==='HISTORY'){
      const id=p[1],from=dec(p[2]),time=Number(p[3]),isGroup=p[4]==='G',target=dec(p[5]),text=dec(p[6]);
      if(p[0]==='MSG') raw(`ACK ${id}`);
      const chat=(isGroup?'group:': 'user:')+(isGroup?target:(from===me?target:from));
      // sent:true -> anything that came from the server is already stored there, so never show "Sending..."
      emit({type:'message',id:'s'+id,serverId:id,chat,from,text,time,sent:true});
    } else if(p[0]==='SENT'){outbox.delete(p[1]);localToServer.set(p[2],p[1]);emit({type:'ack',id:p[1],serverId:p[2]});}
    else if(p[0]==='DELIVERED'){emit({type:'receipt',id:p[1],status:'delivered'});}
    else if(p[0]==='READ'){emit({type:'receipt',id:p[1],status:'read'});}
    else if(p[0]==='ERR'&&p[1]==='REPLACED'){
      // The same account logged in on another device. Do NOT auto-reconnect, or the two devices would kick each other forever.
      stopped=true;emit({type:'loginError',text:'You were signed out because this account logged in on another device.'});
    }
    else if(p[0]==='ERR'){
      const msg=p.slice(1).join(' ');
      if(!loggedIn){stopped=true;emit({type:'loginError',text:friendly(msg)});}
      else emit({type:'failed',text:msg});
    }
  }
  function open(){
    clearTimeout(timer);loggedIn=false;
    if(ws){ws.onclose=null;ws.onerror=null;try{ws.close();}catch(e){}}   // never leave an old socket open
    ws=new WebSocket(url);
    ws.onopen=()=>{const command=auth.mode==='REGISTER'?'REGISTER':'LOGIN';raw(`${command} ${me} ${auth.password} ${auth.gender}`);};
    ws.onmessage=e=>handle(String(e.data));
    ws.onclose=()=>{loggedIn=false;clearInterval(heartbeat);if(stopped)return;emit({type:'status',online:false});timer=setTimeout(open,1500);};
    ws.onerror=()=>ws.close();
    clearInterval(heartbeat);heartbeat=setInterval(()=>{if(ws&&ws.readyState===WebSocket.OPEN)raw('PING');},15000);
  }
  return {
    supportsGroups:true,
    connect(username,password,gender,mode,onEvent){me=username;auth={password,gender,mode};emit=onEvent;stopped=false;open();},
    markRead(serverId){raw(`READ ${serverId}`);},
    send(m){const isGroup=m.chat.startsWith('group:');const target=(isGroup?'G:':'')+m.chat.slice(m.chat.indexOf(':')+1);outbox.set(m.id,{target,text:m.text});if(loggedIn)flush();},
    createGroup(name,members){raw(`GROUP ${enc(name)} ${enc(members.join(','))}`);}
  };
})();
