export function readPngHeader(buffer) {
  if (!Buffer.isBuffer(buffer) || buffer.length < 33) {
    throw new Error("Not a complete PNG header");
  }
  const signature = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  if (!buffer.subarray(0, 8).equals(signature)) throw new Error("Not a PNG file");
  if (buffer.toString("ascii", 12, 16) !== "IHDR") throw new Error("PNG is missing IHDR");

  const width = buffer.readUInt32BE(16);
  const height = buffer.readUInt32BE(20);
  const colorType = buffer[25];
  if (width === 0 || height === 0) throw new Error("PNG has zero dimensions");
  return { width, height, colorType };
}

/** A complete PNG has an IHDR up front and a terminating IEND chunk. */
export function isCompletePng(buffer) {
  if (!Buffer.isBuffer(buffer) || buffer.length < 45) return false;
  try {
    readPngHeader(buffer);
  } catch {
    return false;
  }
  const end = buffer.subarray(buffer.length - 12);
  return end.readUInt32BE(0) === 0 && end.toString("ascii", 4, 8) === "IEND";
}

