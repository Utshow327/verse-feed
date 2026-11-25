const fs = require('fs');
const path = require('path');

const srcDir = __dirname;
const destDir = path.join(__dirname, 'www');

// List of directories/files to include in the Capacitor bundle
const includeList = [
    'index.html',
    'privacy.html',
    'terms.html',
    'verified.html',
    'script_v14.js',
    'style_v5.css',
    'manifest.json',
    'logo.png',
    'data',
    'libs',
    'music'
];

// Files to EXCLUDE from the bundle (loaded from CDN or unused legacy files)
const excludeFiles = new Set([
    'verse_explanations.json',
    'rankings.json',
    'psychology.json',
    'curated_good_verses.json',
    'ort-wasm-simd-threaded.wasm',
    'ort-wasm-simd-threaded.mjs',
    'ort.min.js'
]);

function shouldExclude(fileName) {
    if (excludeFiles.has(fileName)) return true;
    if (fileName.startsWith('explanations_')) return true;
    return false;
}

function copyRecursiveSync(src, dest) {
    const exists = fs.existsSync(src);
    const stats = exists && fs.statSync(src);
    const isDirectory = exists && stats.isDirectory();
    
    if (isDirectory) {
        if (!fs.existsSync(dest)) {
            fs.mkdirSync(dest, { recursive: true });
        }
        fs.readdirSync(src).forEach(childItemName => {
            if (shouldExclude(childItemName)) {
                console.log(`  Skipped ${childItemName} (excluded, loaded from CDN)`);
                return;
            }
            copyRecursiveSync(path.join(src, childItemName), path.join(dest, childItemName));
        });
    } else if (exists) {
        fs.copyFileSync(src, dest);
    }
}

// Clean www directory
if (fs.existsSync(destDir)) {
    fs.rmSync(destDir, { recursive: true, force: true });
}
fs.mkdirSync(destDir, { recursive: true });

// Copy selected files
includeList.forEach(item => {
    const srcPath = path.join(srcDir, item);
    const destPath = path.join(destDir, item);
    
    if (fs.existsSync(srcPath)) {
        copyRecursiveSync(srcPath, destPath);
        console.log(`Copied ${item} successfully.`);
    } else {
        console.warn(`Warning: ${item} not found in source directory.`);
    }
});

console.log('Build completed! Assets copied to www/');
