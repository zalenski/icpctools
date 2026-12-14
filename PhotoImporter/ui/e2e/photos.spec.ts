import { expect, test, type Locator, type Page } from '@playwright/test';

async function expectImage(image: Locator, name: string) {
	await expect(image).toHaveAttribute('alt', name);
	await expect.poll(() => image.evaluate(node => (node as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
}

async function expectThumbnails(gallery: Locator, count: number) {
	const previews = gallery.getByRole('button', { name: /^Preview / });
	await expect(previews).toHaveCount(count);
	for (const preview of await previews.all()) {
		await preview.scrollIntoViewIfNeeded();
		await expect.poll(() => preview.getByRole('img').evaluate(node => (node as HTMLImageElement).naturalWidth)).toBeGreaterThan(0);
	}
}

async function expectClosed(page: Page) {
	await expect(page.getByRole('dialog')).not.toBeVisible();
}

test('preview destination photos, review other photos and confirm deletion', async ({ page }) => {
	const errors: string[] = [];
	page.on('pageerror', error => errors.push(error.message));
	await page.goto('./');
	await expect(page.getByLabel('CDS URL')).not.toHaveValue('');
	await page.getByRole('button', { name: 'List files on CDS' }).click();
	const files = page.locator('section').filter({ has: page.getByRole('heading', { name: /^Files on CDS/ }) });
	await expectThumbnails(files, 2);
	await files.getByRole('button', { name: 'Preview old-1.png', exact: true }).click();
	const viewer = page.getByRole('dialog', { name: 'Photo preview' });
	await expect(viewer).toBeVisible();
	await expectImage(viewer.getByRole('img'), 'old-1.png');
	await page.keyboard.press('ArrowRight');
	await expectImage(viewer.getByRole('img'), 'old-2.png');
	await page.keyboard.press('ArrowLeft');
	await expectImage(viewer.getByRole('img'), 'old-1.png');
	await page.keyboard.press('ArrowLeft');
	await expectImage(viewer.getByRole('img'), 'old-2.png');
	await expect(viewer.getByRole('button')).toHaveCount(0);
	await page.keyboard.press('Escape');
	await expectClosed(page);

	await page.getByRole('button', { name: 'Run once', exact: true }).click();
	await expect(page.getByText('Import complete.', { exact: true })).toBeVisible();
	const cleanup = page.locator('section').filter({ has: page.getByRole('heading', { name: 'Other files in the destination catalog' }) });
	await expectThumbnails(cleanup, 2);
	await expectThumbnails(files, 4);
	await cleanup.getByRole('button', { name: 'Preview old-2.png', exact: true }).click();
	await expectImage(viewer.getByRole('img'), 'old-2.png');
	await page.keyboard.press('ArrowRight');
	await expectImage(viewer.getByRole('img'), 'old-1.png');
	await viewer.getByRole('img').click();
	await expectClosed(page);

	await page.setViewportSize({ width: 390, height: 844 });
	await expectThumbnails(cleanup, 2);
	await expectThumbnails(files, 4);
	expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390);
	await cleanup.getByRole('button', { name: 'Delete these 2 files', exact: true }).click();
	await expect(page.getByText('Selected files deleted.', { exact: true })).toBeVisible();
	await expect(cleanup).toHaveCount(0);
	await expectThumbnails(files, 2);
	await expect(files.getByText('old-1.png', { exact: true })).toHaveCount(0);
	await expect(files.getByText('old-2.png', { exact: true })).toHaveCount(0);

	await page.getByRole('button', { name: 'Run once', exact: true }).click();
	await expect(page.getByText('Import complete.', { exact: true })).toBeVisible();
	await expect(page.getByText('team-1.png: unchanged', { exact: false })).toBeVisible();
	await expect(cleanup).toHaveCount(0);
	expect(errors).toEqual([]);
});
