// Polyfill globalThis.localStorage when Node 22+/25+ experimental webstorage
// exposes an uninitialized localStorage object without Storage methods under jsdom.
if (typeof globalThis.localStorage === 'undefined' || typeof globalThis.localStorage?.getItem !== 'function') {
    const store = new Map();
    const storage = {
        getItem: (key) => (store.has(String(key)) ? store.get(String(key)) : null),
        setItem: (key, value) => { store.set(String(key), String(value)); },
        removeItem: (key) => { store.delete(String(key)); },
        clear: () => { store.clear(); },
        key: (index) => Array.from(store.keys())[index] ?? null,
        get length() { return store.size; }
    };
    Object.defineProperty(globalThis, 'localStorage', {
        value: storage,
        configurable: true,
        writable: true
    });
    if (typeof window !== 'undefined') {
        Object.defineProperty(window, 'localStorage', {
            value: storage,
            configurable: true,
            writable: true
        });
    }
}
