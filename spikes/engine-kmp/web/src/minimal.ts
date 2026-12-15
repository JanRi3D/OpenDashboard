// The smallest useful consumer: what a page pays for the engine and the wrapper alone.
import { ThemeEngine } from './wrapper';

export function firstFrame(themeJson: string, width: number, height: number): number {
  const engine = new ThemeEngine();
  engine.loadTheme(themeJson);
  engine.setViewport(width, height);
  engine.setData('vehicle.speed', 88);
  engine.setData('time.hhmm', '12:47');
  engine.setData('climate.temp', null);
  return engine.produceFrame().layers.length;
}
