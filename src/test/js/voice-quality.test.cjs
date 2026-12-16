const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

const root = `${__dirname}/../../main/resources/static/js`;
function load(file, globals = {}) {
    const context = vm.createContext({ ...globals, Object, Number, Date, Intl, document: { getElementById: () => null } });
    vm.runInContext(fs.readFileSync(`${root}/${file}`, 'utf8'), context);
    return vm.runInContext(file === 'speech.js' ? '({ JapaneseSpeech })' : '({ SpeechText })', context);
}

test('companion profiles keep documented defaults, respect saved overrides, and seal to standard', () => {
    const context = load('speech.js', { window: { speechSynthesis: null, SpeechSynthesisUtterance: null } });
    const parameters = context.JapaneseSpeech.parameters;
    assert.deepEqual({ ...parameters('kappa', { voiceMode: 'companion' }) }, { rate: 1.1, pitch: 1.15, preferFeminineVoice: undefined });
    assert.deepEqual({ ...parameters('bake-tanuki', { voiceMode: 'companion' }) }, { rate: 0.9, pitch: 0.85, preferFeminineVoice: undefined });
    assert.deepEqual({ ...parameters('old-ledger', { voiceMode: 'companion' }) }, { rate: 1, pitch: 1.1, preferFeminineVoice: true });
    assert.deepEqual({ ...parameters('patchwork-mask', { voiceMode: 'companion' }) }, { rate: 0.9, pitch: 1.05, preferFeminineVoice: undefined });
    assert.deepEqual({ ...parameters('sealed', { voiceMode: 'companion' }) }, { rate: 1, pitch: 1, preferFeminineVoice: undefined });
    assert.deepEqual({ ...parameters('kappa', { voiceMode: 'standard', rate: 1.2, pitch: 0.8 }) }, { rate: 1.2, pitch: 0.8, preferFeminineVoice: undefined });
});

test('speech text keeps task facts intact while using warm mask voice and standard sealed voice', () => {
    const { SpeechText } = load('speech-text.js');
    const facts = { today: '2026-12-16', total: 1, tasks: [{ taskName: '期限は12月18日です', dueDate: '2026-12-18' }], overdue: [] };
    const warm = SpeechText.render(facts, 'today', 'patchwork-mask', 'companion');
    assert.match(warm, /期限は12月18日です、期限は12月18日だねぇ。/);
    assert.doesNotMatch(warm, /じゃねぇ/);
    const sealed = SpeechText.render(facts, 'today', 'sealed', 'companion');
    assert.match(sealed, /本日のお務めは1件です。/);
    assert.match(sealed, /期限は12月18日です、期限は12月18日です。/);
    assert.equal(SpeechText.render({}, 'preview', 'sealed', 'standard'), 'これは、つくも帖の読み上げの試聴です。');
});

test('preview picks an available Japanese voice and identifies the one actually selected', () => {
    class Utterance { }
    const japanese = { name: 'ja-JP Haruka Female', lang: 'ja-JP', default: false };
    const defaultJapanese = { name: 'Japanese Default', lang: 'ja-JP', default: true };
    const spoken = [];
    const engine = { getVoices: () => [
        { name: 'English Default', lang: 'en-US', default: true }, defaultJapanese, japanese
    ], cancel() {}, speak: utterance => spoken.push(utterance), addEventListener() {}, removeEventListener() {} };
    const window = { speechSynthesis: engine, SpeechSynthesisUtterance: Utterance };
    const context = load('speech.js', { window });
    const messages = [];
    context.JapaneseSpeech.play('preview sample', message => messages.push(message), {
        context: 'preview', companion: 'old-ledger',
        preferences: { voiceMode: 'companion', toneMode: 'companion' }
    });
    assert.equal(spoken.length, 1);
    assert.equal(spoken[0].voice.name, japanese.name);
    assert.equal(spoken[0].lang, 'ja-JP');
    assert.equal(spoken[0].rate, 1);
    assert.equal(spoken[0].pitch, 1.1);
    assert.match(messages[0], /Haruka Female（ja-JP）/);
});

test('voice feedback preserves the operation result and uses plain speech when sealed', () => {
    const { SpeechText } = load('speech-text.js');
    const message = 'お務めを登録しました。';
    for (const companion of ['kappa', 'bake-tanuki', 'old-ledger', 'patchwork-mask']) {
        const feedback = SpeechText.render({ message }, 'feedback', companion, 'companion');
        assert.equal(feedback.endsWith(message), true);
        assert.equal(feedback === message, false);
    }
    assert.equal(SpeechText.render({ message }, 'feedback', 'sealed', 'companion'), message);
});
