// The hand-written wrapper around the Kotlin engine: four calls, nothing of Kotlin shows through.
import { Engine as KotlinEngine } from '../../engine/build/dist/js/productionLibrary/engine-kmp-engine.mjs';

/** A number, a text, or null for "not available". */
export type DataValue = number | string | null;

export interface Layer {
  readonly name: string;
  /** False if this layer is identical to the previous frame's; a painter can skip it. */
  readonly changed: boolean;
  /** Display list operations. A view on the engine's own memory: no copy is made. */
  readonly ops: Int32Array;
}

export interface FrameData {
  readonly layers: readonly Layer[];
}

export class ThemeEngine {
  private readonly engine = new KotlinEngine();

  /** Throws with the engine's reason if the theme is refused. */
  loadTheme(json: string): void {
    const error = this.engine.loadTheme(json);
    if (error !== '') throw new Error(error);
  }

  /** The drawing area in design units. */
  setViewport(width: number, height: number): void {
    this.engine.setViewport(width, height);
  }

  setData(key: string, value: DataValue): void {
    if (value === null) this.engine.setUnavailable(key);
    else if (typeof value === 'number') this.engine.setNumber(key, value);
    else this.engine.setText(key, value);
  }

  produceFrame(): FrameData {
    const frame = this.engine.frame();
    const layers: Layer[] = [];
    for (let i = 0; i < frame.layerCount; i++) {
      layers.push({ name: frame.layerName(i), changed: frame.layerChanged(i), ops: frame.layerOps(i) });
    }
    return { layers };
  }
}
