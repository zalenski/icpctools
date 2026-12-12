export type PhotoFile = { name: string; size: number; modified: number };
export type RunResult = { log: string[]; failed: number; otherFiles: PhotoFile[]; confirmation: string | null };
export class PhotoApi {
	private token = '';
	constructor(private root: string, private fetcher: typeof fetch = fetch) {}
	photoUrl(file: PhotoFile): string {
		return `${this.root}/photo?${new URLSearchParams({ name: file.name, modified: String(file.modified) })}`;
	}
	async state(): Promise<{ settings: Record<string, string>; hasPassword: boolean; hasKey: boolean }> {
		const state = await this.request('state');
		this.token = state.csrfToken;
		return state;
	}
	async request(path: string, values?: Record<string, string>): Promise<any> {
		const response = await this.fetcher(`${this.root}/${path}`, {
			method: values ? 'POST' : 'GET', cache: 'no-store', credentials: 'same-origin',
			headers: values ? { 'Content-Type': 'application/x-www-form-urlencoded', 'X-Photo-Token': this.token } : {},
			body: values ? new URLSearchParams(values).toString() : undefined
		});
		let result;
		try {
			result = await response.json();
		} catch {
			throw new Error(`Importer returned HTTP ${response.status}`);
		}
		if (!response.ok) {
			throw new Error(result.error || `Importer returned HTTP ${response.status}`);
		}
		return result;
	}
}
