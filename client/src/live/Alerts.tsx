import { useEffect, useState } from 'react'
import { api } from '../api'

export function Alerts({token}:{token:string}) {
  const [key,set]=useState('')
  const [active,enable]=useState(false)
  const [note,show]=useState('')
  const [busy,wait]=useState(false)
  const supported='PushManager' in window && 'Notification' in window && 'serviceWorker' in navigator
  useEffect(()=>{
    if (!supported) return
    api<{publicKey:string}>('/alerts').then(config=>set(config.publicKey)).catch(()=>show('Alerts unavailable'))
    void navigator.serviceWorker.ready.then(r=>r.pushManager.getSubscription()).then(sub=>enable(!!sub))
      .catch(()=>show('Unable to read subscription'))
  },[supported])
  async function toggle() {
    wait(true)
    try {
      if (!active && await Notification.requestPermission()!=='granted') {
        show('Allow notifications in browser settings to subscribe.')
        return
      }
      const registration=await navigator.serviceWorker.getRegistration()
      if (!registration?.active) throw Error()
      const manager=registration.pushManager
      if (active) {
        const sub=await manager.getSubscription()
        if (sub) {
          await api('/alerts',token,{endpoint:sub.endpoint,remove:true})
          await sub.unsubscribe()
        }
        enable(false)
      } else {
        const sub=await manager.subscribe({userVisibleOnly:true,applicationServerKey:key})
        const data=sub.toJSON()
        try { await api('/alerts',token,{endpoint:sub.endpoint,key:data.keys?.p256dh,auth:data.keys?.auth,remove:false}) }
        catch { await sub.unsubscribe();throw Error() }
        enable(true)
      }
      show('')
    } catch { show('Could not change alerts. Check browser support and connection.') }
    finally { wait(false) }
  }
  return <div>
    {supported && (key||active) && <button disabled={busy} onClick={toggle}>{active?'Unsubscribe from wickets':'Notify me of wickets'}</button>}
    <p>{note || (!supported?'Web Push unavailable in this browser':active?'Wicket alerts on for this browser until unsubscribed.':
      !key?'Wicket alerts unavailable on this server':'Alerts apply to this browser, including after sign-out.')}</p>
  </div>
}
