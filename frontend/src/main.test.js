import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { renderRosterUI, isValidMatchResult, resolveHalUrl, transferCaptain, prewarmCloudServices } from './main.js';

describe('HATEOAS UI Contract Tests (ua.cdu.edu.fotius.fspm.valorant)', () => {
    beforeEach(() => {
        localStorage.clear();
        document.body.innerHTML = `
            <div id="env-mode-badge"></div>
            <div id="auth-box"></div>
            <div id="user-select"></div>
            <div id="roster-header"></div>
            <div id="agents-grid"></div>
            <div id="hateoas-actions"></div>
            <div id="match-result-card"></div>
        `;
    });

    afterEach(() => {
        vi.restoreAllMocks();
    });

    it('GIVEN Roster response WITH _links.lock_in THEN renders Lock In button in DOM', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { lock_in: { href: "/api/v1/rosters/r-101/lock", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const lockBtn = document.getElementById('lock-btn');
        expect(lockBtn).not.toBeNull();
        expect(lockBtn.textContent).toBe('LOCK IN ROSTER');
    });

    it("GIVEN null roster with reason 'unauthenticated' THEN shows Not Logged In prompt and pulses auth-box", () => {
        renderRosterUI(null, 'unauthenticated');
        const header = document.getElementById('roster-header');
        expect(header.textContent).toMatch(/Not Logged In/i);
        const gotoBtn = document.getElementById('goto-login-btn');
        expect(gotoBtn).not.toBeNull();
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
    });

    it("GIVEN null roster with reason 'error' THEN clears any pulse and shows no login prompt", () => {
        renderRosterUI(null, 'error');
        const header = document.getElementById('roster-header');
        expect(header.innerHTML).toBe('');
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN authenticated roster THEN clears auth-box pulse left over from a prior prompt', () => {
        renderRosterUI(null, 'unauthenticated');
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN ARCHIVED roster THEN renders UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "ARCHIVED", members: [],
            _links: { unarchive: { href: "/api/v1/rosters/r-101/unarchive", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).not.toBeNull();
        expect(unarchiveBtn.className).toContain('bg-blue-600');
    });

    it('GIVEN DRAFT roster THEN does NOT render UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).toBeUndefined();
    });

    it('GIVEN empty DRAFT roster (members: []) THEN renders 5 EMPTY slot placeholders', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        renderRosterUI(mockRoster);
        const grid = document.getElementById('agents-grid');
        expect(grid.innerHTML).toContain('SLOT #1 EMPTY');
        expect(grid.innerHTML).toContain('SLOT #5 EMPTY');
    });

    it('GIVEN roster response with MISSING members field (malformed) THEN does not crash and renders empty slots', () => {
        const malformedRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT",
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        expect(() => renderRosterUI(malformedRoster)).not.toThrow();
        expect(document.getElementById('agents-grid').innerHTML).toContain('SLOT #1 EMPTY');
    });

    it('GIVEN Roster response WITH _links.transfer_captain THEN renders Make Captain button only for non-captain members', () => {
        const mockRoster = {
            id: "r-101", captainId: "p-001", mapName: "Ascent", status: "DRAFT",
            members: [
                { slot: 1, playerId: "p-001", playerTag: "ProGamer#EUW", agentKey: "jett", roleType: "CAPTAIN" },
                { slot: 2, playerId: "p-002", playerTag: "Tactician#UA", agentKey: "omen", roleType: "PLAYER" }
            ],
            _links: {
                self: { href: "/api/v1/rosters/r-101", method: "GET" },
                transfer_captain: { href: "/api/v1/rosters/r-101/captain", method: "PUT" }
            }
        };
        renderRosterUI(mockRoster);

        const transferBtns = document.querySelectorAll('[data-transfer-captain]');
        expect(transferBtns.length).toBe(1);
        expect(transferBtns[0].getAttribute('data-transfer-captain')).toBe('p-002');
    });

    it('GIVEN Roster response WITHOUT _links.transfer_captain THEN renders NO Make Captain buttons (Pure View)', () => {
        const mockRoster = {
            id: "r-101", captainId: "p-001", mapName: "Ascent", status: "DRAFT",
            members: [
                { slot: 1, playerId: "p-001", playerTag: "ProGamer#EUW", agentKey: "jett", roleType: "CAPTAIN" },
                { slot: 2, playerId: "p-002", playerTag: "Tactician#UA", agentKey: "omen", roleType: "PLAYER" }
            ],
            _links: {
                self: { href: "/api/v1/rosters/r-101", method: "GET" }
            }
        };
        renderRosterUI(mockRoster);

        const transferBtns = document.querySelectorAll('[data-transfer-captain]');
        expect(transferBtns.length).toBe(0);
    });
});

describe('Captain Transfer Flow & Error Handling (/rosters/{id}/captain)', () => {
    const initialDraftRoster = {
        id: "r-101",
        captainId: "p-001",
        mapName: "Ascent",
        status: "DRAFT",
        members: [
            { slot: 1, playerId: "p-001", playerTag: "ProGamer#EUW", agentKey: "jett", roleType: "CAPTAIN" },
            { slot: 2, playerId: "p-002", playerTag: "Tactician#UA", agentKey: "omen", roleType: "PLAYER" }
        ],
        _links: {
            self: { href: "/api/v1/rosters/r-101", method: "GET" },
            transfer_captain: { href: "/api/v1/rosters/r-101/captain", method: "PUT" },
            lock_in: { href: "/api/v1/rosters/r-101/lock", method: "POST" }
        }
    };

    beforeEach(() => {
        localStorage.clear();
        localStorage.setItem('jwt_token', 'jwt-token-for-ProGamer#EUW');
        localStorage.setItem('user_id', 'p-001');
        document.body.innerHTML = `
            <div id="env-mode-badge"></div>
            <div id="auth-box"></div>
            <div id="user-select"></div>
            <div id="roster-header"></div>
            <div id="agents-grid"></div>
            <div id="hateoas-actions"></div>
            <div id="match-result-card"></div>
        `;
    });

    afterEach(() => {
        vi.restoreAllMocks();
    });

    it('GIVEN _links.transfer_captain WHEN PUT returns 200 OK THEN executes Re-GET and refreshes _links & UI', async () => {
        renderRosterUI(structuredClone(initialDraftRoster));
        expect(document.getElementById('lock-btn')).not.toBeNull();
        expect(document.querySelectorAll('[data-transfer-captain]').length).toBe(1);

        const updatedRosterAfterTransfer = {
            id: "r-101",
            captainId: "p-002",
            mapName: "Ascent",
            status: "DRAFT",
            members: [
                { slot: 1, playerId: "p-001", playerTag: "ProGamer#EUW", agentKey: "jett", roleType: "PLAYER" },
                { slot: 2, playerId: "p-002", playerTag: "Tactician#UA", agentKey: "omen", roleType: "CAPTAIN" }
            ],
            // Viewer p-001 is no longer captain -> server omits transfer_captain and lock_in
            _links: {
                self: { href: "/api/v1/rosters/r-101", method: "GET" },
                add_agent: { href: "/api/v1/rosters/r-101/agents", method: "POST" }
            }
        };

        const fetchSpy = vi.spyOn(globalThis, 'fetch')
            .mockResolvedValueOnce(new Response('', { status: 200 }))
            .mockResolvedValueOnce(new Response(JSON.stringify(updatedRosterAfterTransfer), {
                status: 200,
                headers: { 'Content-Type': 'application/hal+json' }
            }));

        await transferCaptain('p-002');

        expect(fetchSpy).toHaveBeenCalledTimes(2);
        const [putUrl, putOpts] = fetchSpy.mock.calls[0];
        expect(putUrl).toContain('/api/v1/rosters/r-101/captain');
        expect(putOpts.method).toBe('PUT');
        expect(JSON.parse(putOpts.body)).toEqual({ newCaptainId: 'p-002' });

        const [reGetUrl] = fetchSpy.mock.calls[1];
        expect(reGetUrl).toContain('/api/v1/rosters/r-101');

        // UI reflects Re-GET: lock_in and transfer_captain buttons are gone
        expect(document.getElementById('lock-btn')).toBeNull();
        expect(document.querySelectorAll('[data-transfer-captain]').length).toBe(0);
    });

    it('GIVEN transferCaptain WHEN API returns 400 Bad Request THEN shows error message and skips Re-GET', async () => {
        renderRosterUI(structuredClone(initialDraftRoster));

        const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
            new Response(JSON.stringify({
                code: 'SELF_CAPTAIN_TRANSFER',
                message: 'newCaptainId must differ from the current captain ID'
            }), { status: 400, headers: { 'Content-Type': 'application/json' } })
        );

        await transferCaptain('p-001');

        expect(fetchSpy).toHaveBeenCalledTimes(1);
        const cardText = document.getElementById('match-result-card').textContent;
        expect(cardText).toContain('400');
        expect(cardText).toContain('newCaptainId must differ from the current captain ID');
    });

    it('GIVEN transferCaptain WHEN API returns 403 Forbidden THEN shows 403 error message and skips Re-GET', async () => {
        renderRosterUI(structuredClone(initialDraftRoster));

        const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
            new Response(JSON.stringify({
                code: 'FORBIDDEN_NOT_CAPTAIN',
                message: 'Only roster captain (p-001) can perform this action'
            }), { status: 403, headers: { 'Content-Type': 'application/json' } })
        );

        await transferCaptain('p-002');

        expect(fetchSpy).toHaveBeenCalledTimes(1);
        const cardText = document.getElementById('match-result-card').textContent;
        expect(cardText).toContain('403');
        expect(cardText).toContain('Only roster captain (p-001) can perform this action');
    });

    it('GIVEN transferCaptain WHEN API returns 409 Conflict THEN shows 409 error message and skips Re-GET', async () => {
        renderRosterUI(structuredClone(initialDraftRoster));

        const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
            new Response(JSON.stringify({
                code: 'ROSTER_NOT_IN_DRAFT',
                message: 'Cannot transfer captain when roster status is LOCKED'
            }), { status: 409, headers: { 'Content-Type': 'application/json' } })
        );

        await transferCaptain('p-002');

        expect(fetchSpy).toHaveBeenCalledTimes(1);
        const cardText = document.getElementById('match-result-card').textContent;
        expect(cardText).toContain('409');
        expect(cardText).toContain('Cannot transfer captain when roster status is LOCKED');
    });
});

describe('Match submission result validation (no false success card)', () => {
    it('GIVEN a well-formed result THEN it is valid', () => {
        expect(isValidMatchResult({ matchId: 'm-1', deltaRR: 17, tierStatus: 'MAINTAINED' })).toBe(true);
    });

    it('GIVEN negative deltaRR THEN still valid', () => {
        expect(isValidMatchResult({ deltaRR: -12, tierStatus: 'DEMOTE' })).toBe(true);
    });

    it('GIVEN error body (no deltaRR/tierStatus) THEN invalid -> must NOT render green', () => {
        const errorBody = { _embedded: { errors: [{ message: 'Roster must be LOCKED' }] } };
        expect(isValidMatchResult(errorBody)).toBe(false);
    });

    it('GIVEN deltaRR missing or non-numeric THEN invalid', () => {
        expect(isValidMatchResult({ tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: 'not-a-number', tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: NaN, tierStatus: 'MAINTAINED' })).toBe(false);
    });

    it('GIVEN null/undefined body THEN invalid', () => {
        expect(isValidMatchResult(null)).toBe(false);
        expect(isValidMatchResult(undefined)).toBe(false);
        expect(isValidMatchResult({})).toBe(false);
    });
});

describe('resolveHalUrl (follow links, never rebuild routes)', () => {
    it('GIVEN an absolute cross-service href THEN used verbatim (frontend need not know the host)', () => {
        expect(resolveHalUrl('http://analytics.internal/api/v1/matches/submit'))
            .toBe('http://analytics.internal/api/v1/matches/submit');
        expect(resolveHalUrl('https://svc.gcp.example/submit'))
            .toBe('https://svc.gcp.example/submit');
    });

    it('GIVEN a service-relative href THEN prefixed with the roster service base', () => {
        const out = resolveHalUrl('/api/v1/rosters/r-101/lock');
        expect(out.endsWith('/api/v1/rosters/r-101/lock')).toBe(true);
        expect(out).not.toBe('/api/v1/rosters/r-101/lock'); // something was prefixed
    });

    it('GIVEN prewarmCloudServices WHEN invoked with live URLs THEN pings /api/v1/health on roster and analytics services', () => {
        const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{"status":"UP"}', { status: 200 }));
        prewarmCloudServices('https://roster.run.app', 'https://analytics.run.app');
        expect(fetchSpy).toHaveBeenCalledTimes(2);
        expect(fetchSpy.mock.calls[0][0]).toBe('https://roster.run.app/api/v1/health');
        expect(fetchSpy.mock.calls[1][0]).toBe('https://analytics.run.app/api/v1/health');
        fetchSpy.mockRestore();
    });

    it('GIVEN prewarmCloudServices WHEN invoked in mock mode THEN skips network calls', () => {
        const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValue(new Response('{"status":"UP"}', { status: 200 }));
        prewarmCloudServices('mock', 'mock');
        expect(fetchSpy).not.toHaveBeenCalled();
        fetchSpy.mockRestore();
    });
});
