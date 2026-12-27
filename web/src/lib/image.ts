// Package pictures (BEAN-005): downscaled to 1280 px on the long edge and re-encoded, aiming at 300 KB or less.
import type { BeanImage } from './beans';

const EDGE = 1280, TARGET = 300 * 1024;

/** Reads a picked file into a stored picture; null when the browser cannot decode it. */
export async function downscale(file: Blob): Promise<{ blob: Blob; image: BeanImage } | null> {
  let bitmap: ImageBitmap;
  try { bitmap = await createImageBitmap(file); } catch { return null; }
  const scale = Math.min(1, EDGE / Math.max(bitmap.width, bitmap.height));
  const width = Math.max(1, Math.round(bitmap.width * scale)), height = Math.max(1, Math.round(bitmap.height * scale));
  const canvas = document.createElement('canvas');
  canvas.width = width; canvas.height = height;
  canvas.getContext('2d')?.drawImage(bitmap, 0, 0, width, height);
  bitmap.close();
  const encode = (type: string, q: number) => new Promise<Blob | null>(ok => canvas.toBlob(ok, type, q));
  // WebP where the browser can write it (toBlob falls back to PNG otherwise), else JPEG; lower the quality until it fits.
  let blob: Blob | null = null;
  for (const type of ['image/webp', 'image/jpeg']) {
    for (const q of [0.85, 0.75, 0.65, 0.5, 0.4]) {
      blob = await encode(type, q);
      if (!blob || blob.type !== type) break;
      if (blob.size <= TARGET) break;
    }
    if (blob?.type === type) break;
  }
  if (!blob || !['image/webp', 'image/jpeg', 'image/png'].includes(blob.type)) return null;
  return { blob, image: { id: 'img-' + crypto.randomUUID(), type: blob.type as BeanImage['type'], bytes: blob.size, width, height } };
}
