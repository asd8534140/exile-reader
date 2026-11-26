'use strict'
{
  let parts = [], result = null, serial = 0
  window.ExileCapture = {
    begin () { parts = []; result = null; serial++ },
    add (part) { parts.push(part) },
    run (encodedOptions) {
      const current = serial
      const im = new Image()
      const base64 = parts.join('')
      parts = []
      im.onerror = () => { if (current === serial) result = { status: 'invalid-capture' } }
      im.onload = () => {
        if (current !== serial) return
        try {
          const settings = JSON.parse(encodedOptions)
          if (im.width * im.height > 8500000) throw new RangeError('Capture too large')
          const canvas = document.createElement('canvas')
          canvas.width = im.width
          canvas.height = im.height
          const ctx = canvas.getContext('2d', { willReadFrequently: true })
          ctx.drawImage(im, 0, 0)
          const rgba = ctx.getImageData(0, 0, im.width, im.height)
          const capture = { width: rgba.width, height: rgba.height, channels: 4, data: rgba.data }
          if (settings.mode === 'currency') {
            result = ExileStash.scanCurrency(capture, settings.client, settings.slots, settings.icons)
          } else {
            result = ExileStash.scanFragments(capture, settings.client, settings.lines, settings.language)
          }
        } catch {
          result = { status: 'invalid-settings' }
        }
      }
      im.src = 'data:image/png;base64,' + base64
    },
    get () { return result }
  }
}
