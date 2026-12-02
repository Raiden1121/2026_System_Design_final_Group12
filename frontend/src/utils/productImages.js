export async function normalizeProductImage(file, converter) {
    const name = file.name.toLowerCase();
    const heif = file.type === 'image/heic' || file.type === 'image/heif'
        || name.endsWith('.heic') || name.endsWith('.heif');
    if (!heif) return file;

    const convert = converter || (await import('heic2any')).default;
    const result = await convert({ blob: file, toType: 'image/jpeg', quality: 0.9 });
    const jpeg = Array.isArray(result) ? result[0] : result;
    const basename = file.name.replace(/\.(heic|heif)$/i, '');
    return new File([jpeg], `${basename}.jpg`, { type: 'image/jpeg' });
}
