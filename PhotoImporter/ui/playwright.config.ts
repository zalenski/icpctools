import { defineConfig } from '@playwright/test';
import { mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const temporary = fileURLToPath(new URL('../../slask/codex/photo-ui-playwright/tmp/', import.meta.url));
mkdirSync(temporary, { recursive: true });
process.env.TMPDIR = temporary;

export default defineConfig({
	testDir: './e2e',
	workers: 1,
	forbidOnly: !!process.env.CI,
	outputDir: '../../slask/codex/photo-ui-playwright/results',
	use: {
		baseURL: 'http://127.0.0.1:8788/photo-importer/',
		browserName: 'chromium',
		viewport: { width: 1280, height: 900 },
		trace: 'retain-on-failure',
		screenshot: 'only-on-failure'
	},
	webServer: {
		command: 'python3 e2e/run-server.py',
		url: 'http://127.0.0.1:8788/photo-importer/',
		timeout: 30000,
		reuseExistingServer: false
	},
	reporter: [
		['list'],
		['html', { open: 'never', outputFolder: '../../slask/codex/photo-ui-playwright/report' }]
	]
});
