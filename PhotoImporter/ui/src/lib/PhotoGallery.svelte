<script lang="ts">
	import { PhotoApi, type PhotoFile } from './api';

	let { files, api }: { files: PhotoFile[]; api: PhotoApi } = $props();
	let viewer: HTMLDialogElement;
	let selected = $state(0);

	function open(index: number) {
		selected = index;
		viewer.showModal();
	}

	function navigate(event: KeyboardEvent) {
		if (!viewer?.open || files.length === 0) {
			return;
		}
		if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
			event.preventDefault();
			selected = (selected + (event.key === 'ArrowRight' ? 1 : -1) + files.length) % files.length;
		}
	}
</script>

<svelte:window onkeydown={navigate} />

<p class="gallery-help">Click a photo to enlarge. Use ← / → to browse; Escape or click to close.</p>
<ul class="photo-grid">
	{#each files as file, index}
		<li>
			<button class="thumbnail" type="button" onclick={() => open(index)} aria-label={`Preview ${file.name}`}>
				<img src={api.photoUrl(file)} alt={file.name} loading="lazy" decoding="async" />
			</button>
			<span class="filename">{file.name}</span>
			<small>{file.size.toLocaleString()} bytes · {new Date(file.modified).toLocaleString()}</small>
		</li>
	{/each}
</ul>

<dialog bind:this={viewer} aria-label="Photo preview" onclick={() => viewer.close()}>
	{#if files[selected]}
		<img src={api.photoUrl(files[selected])} alt={files[selected].name} />
	{/if}
</dialog>

<style>
	.gallery-help { font-size: .85rem; }
	.photo-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 1.25rem; list-style: none; padding: 0; }
	.photo-grid li { min-width: 0; display: grid; gap: .35rem; align-content: start; }
	.thumbnail { padding: .25rem; width: 100%; background: light-dark(#edf0f5, #131c2b); }
	.thumbnail img { width: 100%; height: 140px; object-fit: contain; }
	.filename { overflow-wrap: anywhere; font-size: .9rem; }
	small { font-size: .75rem; }
	dialog { position: fixed; inset: 0; margin: auto; padding: 0; border: 0; max-width: 100vw; max-height: 100dvh; background: transparent; outline: none; }
	dialog::backdrop { background: #000; }
	dialog img { display: block; width: 100vw; height: 100dvh; object-fit: contain; }
</style>
