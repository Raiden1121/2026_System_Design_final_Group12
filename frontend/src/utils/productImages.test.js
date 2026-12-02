import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeProductImage } from './productImages.js';

test('HEIC and HEIF files become browser-displayable JPEG files before upload', async () => {
    for (const name of ['camera.heic', 'camera.heif']) {
        const original = new File(['heif-data'], name, { type: '' });
        const converted = await normalizeProductImage(original, async () =>
            new Blob(['jpeg-data'], { type: 'image/jpeg' }));
        assert.equal(converted.name, 'camera.jpg');
        assert.equal(converted.type, 'image/jpeg');
        assert.equal(await converted.text(), 'jpeg-data');
    }
});

test('a HEIC MIME type converts even when the filename has no extension', async () => {
    const original = new File(['heif-data'], 'camera', { type: 'image/heic' });
    const converted = await normalizeProductImage(original, async () =>
        new Blob(['jpeg-data'], { type: 'image/jpeg' }));
    assert.equal(converted.name, 'camera.jpg');
});

test('ordinary images retain their original file', async () => {
    const png = new File(['png-data'], 'camera.png', { type: 'image/png' });
    assert.equal(await normalizeProductImage(png, () => { throw Error('unexpected conversion'); }), png);
});
