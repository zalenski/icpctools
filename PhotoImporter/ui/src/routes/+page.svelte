<script lang="ts">
	import { onMount } from 'svelte';
	import { resolve } from '$app/paths';
	import { toggleMode } from 'mode-watcher';
	import ICPCtools from '@icpctools/contest-ui/ICPCtools';
	import { PhotoApi, type PhotoFile, type RunResult } from '../lib/api';
	const api = new PhotoApi(`${resolve('/').replace(/\/$/, '')}/api`);
	let settings: Record<string, string> = $state({ cds: '', user: '', password: '', source: '', catalog: 'photos', 'max-width': '', 'max-height': '', 'flickr-key': '', tag: '' });
	let overwrite = $state(false);
	let insecure = $state(false);
	let hasPassword = $state(false);
	let hasKey = $state(false);
	let busy = $state(false);
	let error = $state('');
	let notice = $state('');
	let files: PhotoFile[] = $state([]);
	let result: RunResult | null = $state(null);
	onMount(() => {
		void api.state().then(state => {
			settings = { ...settings, ...state.settings };
			overwrite = settings.overwrite === 'true';
			insecure = settings['insecure-cds'] === 'true';
			hasPassword = state.hasPassword;
			hasKey = state.hasKey;
		}).catch(e => { error = String(e.message); });
	});
	function values() {
		return { ...Object.fromEntries(Object.entries(settings).map(([key, value]) => [key, String(value ?? '')])), overwrite: String(overwrite), 'insecure-cds': String(insecure) };
	}
	async function action(name: 'save' | 'run' | 'files' | 'delete-other') {
		busy = true;
		error = '';
		notice = '';
		try {
			if (name === 'delete-other') {
				await api.request(name, { confirmation: result?.confirmation || '' });
				result = null;
				notice = 'Selected files deleted.';
			} else if (name === 'run') {
				result = null;
				result = await api.request(name, values());
				notice = result?.failed ? 'Import finished with errors. No deletion is offered.' : 'Import complete.';
			} else {
				await api.request('save', values());
				result = null;
				notice = 'Settings saved on this importer.';
			}
			settings.password = '';
			settings['flickr-key'] = '';
			const state = await api.state();
			hasPassword = state.hasPassword;
			hasKey = state.hasKey;
			if (name !== 'save') {
				files = (await api.request('files')).files;
			}
		} catch (e) {
			error = e instanceof Error ? e.message : String(e);
		} finally {
			busy = false;
		}
	}
</script>

<svelte:head><title>Photo importer · ICPC tools</title></svelte:head>
<header><div class="brand"><ICPCtools /> <strong>Photo importer</strong></div><button onclick={toggleMode} aria-label="Toggle theme">◐</button></header>
<main>
	<h1>Bring photos to CDS</h1>
	<p>Import a local folder or Flickr album. Images are prepared here and uploaded to your photo catalog.</p>
	{#if error}<p class="error" role="alert">{error}</p>{/if}
	{#if notice}<p role="status">{notice}</p>{/if}
	<form onsubmit={event => { event.preventDefault(); void action('run'); }}>
		<fieldset disabled={busy} oninput={() => { result = null; }}>
			<legend>Connection and source</legend>
			<div class="fields">
				<label>CDS URL<input type="url" bind:value={settings.cds} placeholder="https://cds.example" required /></label>
				<label>User<input bind:value={settings.user} autocomplete="username" required /></label>
				<label>Password<input type="password" bind:value={settings.password} autocomplete="current-password" placeholder={hasPassword ? 'Saved · leave blank to keep' : 'Password'} /></label>
				<label>Source<input bind:value={settings.source} placeholder="/path/to/photos or Flickr album URL" required /></label>
				<label>Catalog<input bind:value={settings.catalog} placeholder="photos or teams" /></label>
				<label>Flickr API key<input type="password" bind:value={settings['flickr-key']} placeholder={hasKey ? 'Saved · leave blank to keep' : 'Only needed for Flickr'} /></label>
				<label>Flickr tag (optional)<input bind:value={settings.tag} /></label>
				<label>Maximum width<input type="number" min="0" bind:value={settings['max-width']} placeholder="No limit" /></label>
				<label>Maximum height<input type="number" min="0" bind:value={settings['max-height']} placeholder="No limit" /></label>
			</div>
			<label class="check"><input type="checkbox" bind:checked={overwrite} /> Overwrite existing files with different contents</label>
			<label class="check"><input type="checkbox" bind:checked={insecure} /> Allow a self-signed CDS certificate</label>
			<div class="actions"><button class="primary" type="submit">{busy ? 'Importing…' : 'Run once'}</button><button type="button" onclick={() => action('save')}>Save settings</button><button type="button" onclick={() => action('files')}>List files on CDS</button></div>
		</fieldset>
	</form>
	{#if busy}<p role="status">Working… Keep this page open for the result.</p>{/if}
	{#if result}
		<section><h2>Import result</h2><pre>{result.log.join('\n') || 'No images found.'}</pre></section>
		{#if result.confirmation && result.otherFiles.length}
			<section class="cleanup"><h2>Other files in the destination catalog</h2><p>These files were not in this import. Deleting them affects this whole catalog, including manually uploaded files.</p><ul>{#each result.otherFiles as file}<li>{file.name} · {file.size} bytes</li>{/each}</ul><button disabled={busy} onclick={() => action('delete-other')}>Delete these {result.otherFiles.length} files</button></section>
		{/if}
	{/if}
	<section><h2>Files on CDS <small>{files.length}</small></h2>{#if files.length}<div class="scroll"><table><thead><tr><th>Filename</th><th>Bytes</th><th>Modified</th></tr></thead><tbody>{#each files as file}<tr><td>{file.name}</td><td>{file.size}</td><td>{new Date(file.modified).toLocaleString()}</td></tr>{/each}</tbody></table></div>{:else}<p>Use “List files on CDS” to inspect the destination.</p>{/if}</section>
</main>
