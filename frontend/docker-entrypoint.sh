#!/bin/sh
set -e

# Inside Docker Compose, route all API/AI calls through the same-origin Nginx proxy ("" base)
cat << 'EOF' > /usr/share/nginx/html/config.js
window.EXAMIQ_CONFIG = {
  API_BASE: "",
  AI_BASE: ""
};
window.examiqApiUrl = function (path) {
  return path.charAt(0) === "/" ? path : "/" + path;
};
window.examiqAiUrl = function (path) {
  return path.charAt(0) === "/" ? path : "/" + path;
};
EOF

exec nginx -g "daemon off;"
