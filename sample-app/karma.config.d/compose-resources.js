// Serves bundled Compose Multiplatform resources (Montage KMP Pretendard fonts & icons)
// under `/composeResources/` during Karma browser tests.
const path = require("path");
const fs = require("fs");

const candidateDirs = [
    path.resolve(config.basePath, "../../../../sample-app/build/processedResources/wasmJs/main/composeResources"),
    path.resolve(config.basePath, "../../../../sample-app/build/processedResources/wasmJs/test/composeResources"),
    path.resolve(config.basePath, "../kotlin/composeResources"),
];

const resourcesDir = candidateDirs.find((dir) => fs.existsSync(dir));
if (resourcesDir) {
    config.files = config.files || [];
    config.files.push({
        pattern: path.join(resourcesDir, "**/*"),
        watched: false,
        included: false,
        served: true,
        nocache: false,
    });
    config.proxies = config.proxies || {};
    config.proxies["/composeResources/"] = "/absolute" + resourcesDir + "/";
}
