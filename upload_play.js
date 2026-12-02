#!/usr/bin/env node
/**
 * Zero-dependency Google Play Developer API v3 uploader for VerseFeed (com.verse.feed).
 *
 * Usage:
 *   node upload_play.js --check                    # Verify API key & Play Console permissions
 *   node upload_play.js internal                   # Upload app-release.aab to Internal Testing
 *   node upload_play.js internal --notes "Fixes"   # Upload with custom release notes
 */

const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const https = require('https');

const PACKAGE_NAME = 'com.verse.feed';
const DEFAULT_KEY_PATH = path.join(__dirname, 'play-api-key.json');
const DEFAULT_AAB_PATH = path.join(__dirname, 'app-release.aab');
const ALLOWED_TRACKS = new Set(['internal', 'alpha', 'beta', 'production']);

function base64UrlEncode(input) {
    const buf = Buffer.isBuffer(input) ? input : Buffer.from(String(input), 'utf8');
    return buf.toString('base64').replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_');
}

function httpsJsonRequest(urlString, options = {}) {
    return new Promise((resolve, reject) => {
        const url = new URL(urlString);
        const headers = Object.assign({}, options.headers || {});
        let bodyBuf = null;
        if (options.body !== undefined && options.body !== null) {
            bodyBuf = Buffer.isBuffer(options.body) ? options.body : Buffer.from(String(options.body), 'utf8');
            if (!headers['Content-Length'] && !headers['content-length']) {
                headers['Content-Length'] = bodyBuf.length;
            }
        }

        const req = https.request({
            hostname: url.hostname,
            port: url.port || 443,
            path: url.pathname + url.search,
            method: options.method || 'GET',
            headers,
            timeout: options.timeoutMs || 60000
        }, (res) => {
            const chunks = [];
            res.on('data', (c) => chunks.push(c));
            res.on('end', () => {
                const raw = Buffer.concat(chunks).toString('utf8');
                let json = null;
                try { json = raw ? JSON.parse(raw) : null; } catch (_) {}
                resolve({
                    status: res.statusCode || 0,
                    headers: res.headers,
                    raw,
                    json
                });
            });
        });

        req.on('timeout', () => req.destroy(new Error('HTTP request timed out')));
        req.on('error', reject);
        if (bodyBuf) req.write(bodyBuf);
        req.end();
    });
}

function streamFilePut(uploadUrl, filePath, contentType) {
    return new Promise((resolve, reject) => {
        const stat = fs.statSync(filePath);
        const totalBytes = stat.size;
        const url = new URL(uploadUrl);

        const req = https.request({
            hostname: url.hostname,
            port: url.port || 443,
            path: url.pathname + url.search,
            method: 'PUT',
            headers: {
                'Content-Type': contentType,
                'Content-Length': totalBytes
            },
            timeout: 10 * 60 * 1000
        }, (res) => {
            const chunks = [];
            res.on('data', (c) => chunks.push(c));
            res.on('end', () => {
                const raw = Buffer.concat(chunks).toString('utf8');
                let json = null;
                try { json = raw ? JSON.parse(raw) : null; } catch (_) {}
                resolve({ status: res.statusCode || 0, headers: res.headers, raw, json });
            });
        });

        req.on('timeout', () => req.destroy(new Error('Upload timed out after 10 minutes')));
        req.on('error', reject);

        let uploaded = 0;
        let lastPct = -10;
        const stream = fs.createReadStream(filePath, { highWaterMark: 256 * 1024 });
        stream.on('data', (chunk) => {
            uploaded += chunk.length;
            const pct = Math.floor((uploaded / totalBytes) * 100);
            if (pct >= lastPct + 10 || uploaded === totalBytes) {
                lastPct = pct;
                process.stdout.write(`\rUploading AAB: ${pct}% (${(uploaded / 1048576).toFixed(1)} / ${(totalBytes / 1048576).toFixed(1)} MB)`);
            }
        });
        stream.on('error', (err) => {
            req.destroy(err);
            reject(err);
        });
        stream.on('end', () => process.stdout.write('\n'));
        stream.pipe(req);
    });
}

async function getAccessToken(serviceAccount) {
    const nowSec = Math.floor(Date.now() / 1000);
    const header = { alg: 'RS256', typ: 'JWT' };
    const claimSet = {
        iss: serviceAccount.client_email,
        scope: 'https://www.googleapis.com/auth/androidpublisher',
        aud: serviceAccount.token_uri || 'https://oauth2.googleapis.com/token',
        iat: nowSec,
        exp: nowSec + 3600
    };

    const unsignedJwt = `${base64UrlEncode(JSON.stringify(header))}.${base64UrlEncode(JSON.stringify(claimSet))}`;
    const signer = crypto.createSign('RSA-SHA256');
    signer.update(unsignedJwt);
    signer.end();
    const signature = base64UrlEncode(signer.sign(serviceAccount.private_key));
    const assertion = `${unsignedJwt}.${signature}`;

    const formBody = new URLSearchParams({
        grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
        assertion
    }).toString();

    const resp = await httpsJsonRequest(claimSet.aud, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: formBody
    });

    if (resp.status !== 200 || !resp.json || !resp.json.access_token) {
        throw new Error(`OAuth token exchange failed (HTTP ${resp.status}): ${resp.raw}`);
    }
    return resp.json.access_token;
}

function parseArgs(argv) {
    const opts = {
        checkOnly: false,
        track: 'internal',
        aabPath: DEFAULT_AAB_PATH,
        keyPath: DEFAULT_KEY_PATH,
        releaseNotes: 'Instant zero-delay Feed Native Ads, more frequent ads (every 2-3 verses), and new Books section Native Ad break card.',
        status: 'completed'
    };

    for (let i = 0; i < argv.length; i++) {
        const arg = argv[i];
        if (arg === '--check') {
            opts.checkOnly = true;
        } else if (arg === '--aab' && argv[i + 1]) {
            opts.aabPath = path.resolve(argv[++i]);
        } else if (arg === '--key' && argv[i + 1]) {
            opts.keyPath = path.resolve(argv[++i]);
        } else if (arg === '--notes' && argv[i + 1]) {
            opts.releaseNotes = argv[++i];
        } else if (arg === '--status' && argv[i + 1]) {
            opts.status = argv[++i];
        } else if (!arg.startsWith('-') && ALLOWED_TRACKS.has(arg.toLowerCase())) {
            opts.track = arg.toLowerCase();
        }
    }
    return opts;
}

async function main() {
    const opts = parseArgs(process.argv.slice(2));

    if (!fs.existsSync(opts.keyPath)) {
        console.error(`ERROR: Key file not found at ${opts.keyPath}`);
        process.exit(1);
    }

    const sa = JSON.parse(fs.readFileSync(opts.keyPath, 'utf8'));
    if (!sa.client_email || !sa.private_key) {
        console.error('ERROR: Invalid service account JSON key file.');
        process.exit(1);
    }

    console.log(`Authenticating as ${sa.client_email}...`);
    const token = await getAccessToken(sa);
    const authHeaders = { Authorization: `Bearer ${token}` };
    const apiBase = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE_NAME}`;

    // Step 1: Create an edit to verify permissions (and prepare upload)
    console.log(`Opening Google Play edit for ${PACKAGE_NAME}...`);
    const editResp = await httpsJsonRequest(`${apiBase}/edits`, {
        method: 'POST',
        headers: Object.assign({ 'Content-Type': 'application/json' }, authHeaders),
        body: '{}'
    });

    if (editResp.status === 403 || editResp.status === 401) {
        console.error(`\nACCESS NOT GRANTED YET (HTTP ${editResp.status}).`);
        console.error(`Invite ${sa.client_email} in Google Play Console -> Users and permissions -> Invite new users`);
        console.error(`with permission "Release apps to testing tracks", then re-run this script.`);
        console.error(`Google response: ${editResp.raw}`);
        process.exit(2);
    }
    if (editResp.status < 200 || editResp.status >= 300 || !editResp.json || !editResp.json.id) {
        throw new Error(`Failed to open Play edit (HTTP ${editResp.status}): ${editResp.raw}`);
    }

    const editId = editResp.json.id;

    if (opts.checkOnly) {
        // List tracks to confirm access cleanly, then delete the temporary edit
        const tracksResp = await httpsJsonRequest(`${apiBase}/edits/${editId}/tracks`, {
            method: 'GET',
            headers: authHeaders
        });
        await httpsJsonRequest(`${apiBase}/edits/${editId}`, {
            method: 'DELETE',
            headers: authHeaders
        }).catch(() => {});

        console.log('SUCCESS! Google Play Console API access is LIVE!');
        if (tracksResp.json && Array.isArray(tracksResp.json.tracks)) {
            for (const tr of tracksResp.json.tracks) {
                const versions = (tr.releases || [])
                    .map(r => `${(r.versionCodes || []).join(',')} (${r.status})`)
                    .join(' | ');
                console.log(`  Track [${tr.track}]: ${versions || 'no releases yet'}`);
            }
        }
        return;
    }

    if (!fs.existsSync(opts.aabPath)) {
        console.error(`ERROR: AAB file not found at ${opts.aabPath}`);
        process.exit(1);
    }

    const stat = fs.statSync(opts.aabPath);
    console.log(`Starting resumable upload of ${path.basename(opts.aabPath)} (${(stat.size / 1048576).toFixed(2)} MB) to track "${opts.track}"...`);

    // Step 2: Initiate resumable upload
    const initUrl = `https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${PACKAGE_NAME}/edits/${editId}/bundles?uploadType=resumable`;
    const initResp = await httpsJsonRequest(initUrl, {
        method: 'POST',
        headers: Object.assign({
            'X-Upload-Content-Type': 'application/octet-stream',
            'X-Upload-Content-Length': String(stat.size),
            'Content-Length': '0'
        }, authHeaders)
    });

    const uploadSessionUrl = initResp.headers.location;
    if (initResp.status < 200 || initResp.status >= 300 || !uploadSessionUrl) {
        throw new Error(`Failed to start bundle upload session (HTTP ${initResp.status}): ${initResp.raw}`);
    }

    // Step 3: Stream AAB binary
    const uploadResp = await streamFilePut(uploadSessionUrl, opts.aabPath, 'application/octet-stream');
    if (uploadResp.status < 200 || uploadResp.status >= 300 || !uploadResp.json || !uploadResp.json.versionCode) {
        throw new Error(`Bundle upload failed (HTTP ${uploadResp.status}): ${uploadResp.raw}`);
    }

    const versionCode = uploadResp.json.versionCode;
    console.log(`Bundle uploaded! Google Play accepted versionCode ${versionCode}.`);

    // Step 4: Assign bundle to the requested track
    async function putTrack(releaseStatus) {
        const trackPayload = {
            track: opts.track,
            releases: [{
                versionCodes: [String(versionCode)],
                status: releaseStatus,
                releaseNotes: [{
                    language: 'en-US',
                    text: opts.releaseNotes
                }]
            }]
        };
        return httpsJsonRequest(`${apiBase}/edits/${editId}/tracks/${opts.track}`, {
            method: 'PUT',
            headers: Object.assign({ 'Content-Type': 'application/json' }, authHeaders),
            body: JSON.stringify(trackPayload)
        });
    }

    let trackResp = await putTrack(opts.status);
    if (trackResp.status === 400 && opts.status === 'completed' && /draft/i.test(trackResp.raw)) {
        console.log('Google Play requested draft status for this track; retrying as draft...');
        trackResp = await putTrack('draft');
    }
    if (trackResp.status < 200 || trackResp.status >= 300) {
        throw new Error(`Failed to assign track "${opts.track}" (HTTP ${trackResp.status}): ${trackResp.raw}`);
    }

    // Step 5: Commit edit
    console.log('Committing release to Google Play...');
    const commitResp = await httpsJsonRequest(`${apiBase}/edits/${editId}:commit`, {
        method: 'POST',
        headers: Object.assign({ 'Content-Type': 'application/json' }, authHeaders),
        body: '{}'
    });
    if (commitResp.status < 200 || commitResp.status >= 300) {
        throw new Error(`Failed to commit release (HTTP ${commitResp.status}): ${commitResp.raw}`);
    }

    console.log(`\nSUCCESS! VerseFeed versionCode ${versionCode} is now live on Google Play track "${opts.track}"!`);
}

main().catch((err) => {
    console.error('\nUPLOAD FAILED:', err.message || err);
    process.exit(1);
});
