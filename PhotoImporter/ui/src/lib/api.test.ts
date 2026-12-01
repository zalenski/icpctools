import { expect, it, vi } from 'vitest';
import { PhotoApi } from './api';

it('uses form parameters and a token for mutations', async () => {
	const fetcher = vi.fn<typeof fetch>()
		.mockResolvedValueOnce(Response.json({ settings: {}, csrfToken: 'token', hasPassword: false, hasKey: false }))
		.mockResolvedValueOnce(Response.json({}));
	const api = new PhotoApi('/photo-importer/api', fetcher);
	await api.state();
	await api.request('run', { source: '/photos/räv + one', overwrite: 'true' });
	expect(fetcher.mock.calls[1][0]).toBe('/photo-importer/api/run');
	const request = fetcher.mock.calls[1][1];
	expect(request?.headers).toEqual({ 'Content-Type': 'application/x-www-form-urlencoded', 'X-Photo-Token': 'token' });
	expect(new URLSearchParams(request?.body as string).get('source')).toBe('/photos/räv + one');
});

it('shows backend errors and non-JSON failures', async () => {
	const api = new PhotoApi('/api', vi.fn<typeof fetch>()
		.mockResolvedValueOnce(Response.json({ error: 'Import had errors' }, { status: 400 }))
		.mockResolvedValueOnce(new Response('forbidden', { status: 403 })));
	await expect(api.request('run', {})).rejects.toThrow('Import had errors');
	await expect(api.request('state')).rejects.toThrow('HTTP 403');
});

it('builds preview URLs without credentials and preserves filenames', () => {
	const api = new PhotoApi('/photo-importer/api');
	const url = new URL(api.photoUrl({ name: 'räv + #one.png', size: 20, modified: 123 }), 'http://localhost');
	expect(url.pathname).toBe('/photo-importer/api/photo');
	expect(url.searchParams.get('name')).toBe('räv + #one.png');
	expect(url.searchParams.get('modified')).toBe('123');
});
