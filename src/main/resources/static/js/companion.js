(async () => {
  const character = document.querySelector('#companion-character');
  const animation = document.querySelector('#companion-animation');
  const image = document.querySelector('#companion-art');
  const play = document.querySelector('#companion-play');
  if (!character || !animation || !image) return;
  const debugging = new URLSearchParams(location.search).get('companionDebug') === '1';
  document.querySelector('.companion-lab').hidden = !debugging;
  // Legacy values are not assigned to a character automatically.
  const characterIds = [...character.options].map(option => option.value);
  const selectedCharacter = characterIds.includes(document.body.dataset.companion)
    ? document.body.dataset.companion : null;
  const staticFallbacks = {
    kappa: 'characters/kappa/static/kappa-base.png',
    'bake-tanuki': 'characters/bake-tanuki/static/bake-tanuki-human-base.png',
    'old-ledger': 'characters/old-ledger/static/old-ledger-base.png',
    'patchwork-mask': 'characters/patchwork-mask/static/patchwork-mask-base.png'
  };
  let manifest;
  try {
    const response = await fetch('/images/companions/animation-manifest.json', {cache:'no-store'});
    if (!response.ok) throw new Error('Companion manifest unavailable');
    manifest = await response.json();
  } catch {
    manifest = {animations: [], staticFallbacks: Object.fromEntries(
      Object.entries(staticFallbacks).map(([id, path]) => [id, {base:path}]))};
  }
  const names = {'kappa':'河童','bake-tanuki':'化け狸','old-ledger':'古帳面の付喪神','patchwork-mask':'忘れ面・継ぎ布の妖怪'};
  const staticPath = (id, state='base') => `/images/companions/${manifest.staticFallbacks[id]?.[state] || manifest.staticFallbacks[id]?.base}`;
  if (selectedCharacter) character.value = selectedCharacter;
  if (!debugging && !selectedCharacter) image.hidden = true;
  let token = 0;
  function refresh() {
    const id = character.value;
    const available = manifest.animations.filter(a => a.characterId === id);
    animation.replaceChildren(...available.map(a => new Option(a.animationId, a.animationId)));
    if (debugging || selectedCharacter) image.src = staticPath(id);
    image.alt = debugging || selectedCharacter ? names[id] : '';
    if (debugging) {
      const name = document.querySelector('.companion-name');
      if (name) name.textContent = names[id];
    }
  }
  const previewKey = SharedState.storageKey('tsukumo-companion-preview');
  const storedCharacter = localStorage.getItem(previewKey);
  if (debugging && [...character.options].some(option => option.value === storedCharacter)) character.value = storedCharacter;
  character.addEventListener('change', () => { localStorage.setItem(previewKey, character.value); token++; refresh(); });
  animation.addEventListener('change', () => { token++; image.src = staticPath(character.value); });
  document.querySelector('#companion-static').addEventListener('click', () => { token++; image.src = staticPath(character.value); });
  image.addEventListener('error', () => { image.hidden = true; });
  image.addEventListener('load', () => {
    image.hidden = !debugging && !selectedCharacter;
  });
  play.addEventListener('click', async () => {
    // All 82 motions are for development review only, including the 25 on hold.
    // No production animation is approved yet; future assets keep the manifest interface.
    if (!debugging) return;
    const id = character.value, selected = animation.value, run = ++token;
    const data = manifest.animations.find(a => a.characterId === id && a.animationId === selected);
    if (!data) return;
    const fallback = `/images/companions/${data.staticFallbackPath || `characters/${id}/static/${id}-base.png`}`;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) { image.src = fallback; return; }
    try {
      let cycle = 0;
      while (cycle++ < (data.playback?.loop ? Number.POSITIVE_INFINITY : 1)) for (const frame of data.frames) {
        if (run !== token) return;
        image.src = `/images/companions/${frame.path}`;
        await new Promise((resolve, reject) => { image.onload = resolve; image.onerror = reject; });
        await new Promise(resolve => setTimeout(resolve, frame.durationMs || data.playback?.frameDurationMs || 120));
      }
      if (run === token) image.src = staticPath(id, data.endState);
    } catch { if (run === token) image.src = fallback; }
  });
  refresh();
})();
