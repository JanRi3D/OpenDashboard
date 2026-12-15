// The thin browser painter: draws a display list on a 2D canvas.
import type { FrameData } from './wrapper';

const OP_RECT = 1;
const OP_RRECT = 2;
const OP_LINE = 3;
const OP_GLYPHS = 4;

function css(argb: number): string {
  const a = (argb >>> 24) / 255;
  return `rgba(${(argb >>> 16) & 255},${(argb >>> 8) & 255},${argb & 255},${a})`;
}

/** [scale] is device pixels per design unit. */
export function paint(ctx: CanvasRenderingContext2D, frame: FrameData, scale: number): void {
  const k = scale / 64;
  for (const layer of frame.layers) {
    const o = layer.ops;
    let p = 0;
    while (p < o.length) {
      switch (o[p]) {
        case OP_RECT:
          ctx.fillStyle = css(o[p + 5]!);
          ctx.fillRect(o[p + 1]! * k, o[p + 2]! * k, o[p + 3]! * k, o[p + 4]! * k);
          p += 6;
          break;
        case OP_RRECT:
          ctx.fillStyle = css(o[p + 6]!);
          ctx.beginPath();
          ctx.roundRect(o[p + 1]! * k, o[p + 2]! * k, o[p + 3]! * k, o[p + 4]! * k, o[p + 5]! * k);
          ctx.fill();
          p += 7;
          break;
        case OP_LINE:
          ctx.strokeStyle = css(o[p + 6]!);
          ctx.lineWidth = o[p + 5]! * k;
          ctx.beginPath();
          ctx.moveTo(o[p + 1]! * k, o[p + 2]! * k);
          ctx.lineTo(o[p + 3]! * k, o[p + 4]! * k);
          ctx.stroke();
          p += 7;
          break;
        case OP_GLYPHS: {
          // Spike 0.2 has no real font: each glyph is the character itself in a system face,
          // at the position the engine decided. Spacing looks uneven; spike 0.3 deals with text.
          ctx.fillStyle = css(o[p + 3]!);
          ctx.font = `${o[p + 2]! * k}px sans-serif`;
          const baseline = o[p + 4]! * k;
          const count = o[p + 5]!;
          p += 6;
          for (let i = 0; i < count; i++) {
            ctx.fillText(String.fromCharCode(o[p]!), o[p + 1]! * k, baseline);
            p += 2;
          }
          break;
        }
        default:
          throw new Error(`unknown operation ${o[p]} at ${p}`);
      }
    }
  }
}
