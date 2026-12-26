import { historySize, valid } from './model'
import type { View } from './model'

let connection: Promise<IDBDatabase> | undefined
function open() {
  return connection ??= new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open('krikbuzz-feed', 1)
    request.onupgradeneeded = () => request.result.createObjectStore('matches')
    request.onsuccess = () => resolve(request.result)
    request.onerror = request.onblocked = () => reject(Error('Storage unavailable'))
  })
}

export async function restore(): Promise<View | undefined> {
  try {
    const db = await open()
    return await new Promise<View | undefined>(resolve => {
      const read = db.transaction('matches').objectStore('matches').get('demo')
      read.onerror = () => resolve(undefined)
      read.onsuccess = () => {
        const view: View = read.result
        const balls = view?.balls
        const seq = view?.snapshot?.seq
        try {
          resolve(view?.schema === 1 && Number.isSafeInteger(view.savedAt) && valid(view?.snapshot) && Array.isArray(balls) && balls.length === Math.min(seq, historySize)
          && balls.every((b, i) => b?.matchId === 'demo' && b.type === 'ball' && b.outcome && b.score
            && b.seq === seq - balls.length + i + 1) ? view : undefined)
        } catch { resolve(undefined) }
      }
    })
  } catch { return undefined }
}

export async function save(view: View) {
  try {
    const db = await open()
    const tx = db.transaction('matches', 'readwrite')
    const store = tx.objectStore('matches')
    const read = store.get('demo')
    read.onsuccess = () => {
      // Another tab may already have committed a newer score.
      if (!(read.result?.snapshot?.seq > view.snapshot.seq)) store.put(view, 'demo')
    }
    return await new Promise<boolean>(resolve => {
      tx.oncomplete = () => resolve(true)
      tx.onabort = tx.onerror = () => resolve(false)
    })
  } catch { return false }
}
