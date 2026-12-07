function getStarted() {
    window.location.href = 'auth.html';
}

(function initAntigravityHero() {
    const canvas = document.getElementById('antigravity-canvas');
    const heroSection = document.getElementById('hero');
    const pixieStage = document.getElementById('pixie-stage');

    if (!canvas || !heroSection) {
        return;
    }

    const ctx = canvas.getContext('2d');
    if (!ctx) {
        return;
    }

    let particles = [];
    let logicalWidth = 0;
    let logicalHeight = 0;
    const mouse = { x: -1000, y: -1000 };

    // Google Antigravity Color Palette
    const colors = ['#4285F4', '#9B72CB', '#D96570', '#F4B400', '#34A853', '#6366F1'];

    function createParticles() {
        particles = [];
        const spacing = 34;

        for (let x = 0; x < logicalWidth; x += spacing) {
            for (let y = 0; y < logicalHeight; y += spacing) {
                particles.push({
                    baseX: x,
                    baseY: y,
                    x: x,
                    y: y,
                    color: colors[Math.floor(Math.random() * colors.length)],
                    phase: x * 0.015 + y * 0.015,
                    size: Math.random() * 2 + 4.5,
                });
            }
        }
    }

    function resizeCanvas() {
        const dpr = Math.min(window.devicePixelRatio || 1, 2);
        logicalWidth = heroSection.offsetWidth;
        logicalHeight = heroSection.offsetHeight;
        canvas.width = Math.round(logicalWidth * dpr);
        canvas.height = Math.round(logicalHeight * dpr);
        ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
        createParticles();
    }

    function clamp(val, min, max) {
        return Math.min(max, Math.max(min, val));
    }

    heroSection.addEventListener('mousemove', (e) => {
        const rect = heroSection.getBoundingClientRect();
        mouse.x = e.clientX - rect.left;
        mouse.y = e.clientY - rect.top;

        if (pixieStage) {
            const stageRect = pixieStage.getBoundingClientRect();
            const centerX = stageRect.left + stageRect.width / 2;
            const centerY = stageRect.top + stageRect.height / 2;
            const rotateY = clamp((e.clientX - centerX) / 25, -14, 14).toFixed(2);
            const rotateX = clamp(-(e.clientY - centerY) / 25, -14, 14).toFixed(2);
            pixieStage.style.transform = `perspective(900px) rotateX(${rotateX}deg) rotateY(${rotateY}deg)`;
        }
    });

    heroSection.addEventListener('mouseleave', () => {
        mouse.x = -1000;
        mouse.y = -1000;
        if (pixieStage) {
            pixieStage.style.transform = 'perspective(900px) rotateX(0deg) rotateY(0deg)';
        }
    });

    function animateParticles() {
        ctx.clearRect(0, 0, logicalWidth, logicalHeight);
        const widthRef = logicalWidth || 1;
        const repelRadius = 160;

        particles.forEach((p) => {
            p.phase += 0.025;
            let waveX = Math.cos(p.phase) * 7;
            let waveY = Math.sin(p.phase) * 7;

            const dx = mouse.x - (p.baseX + waveX);
            const dy = mouse.y - (p.baseY + waveY);
            const dist = Math.sqrt(dx * dx + dy * dy);

            if (dist > 0.001 && dist < repelRadius) {
                const force = (repelRadius - dist) / repelRadius;
                waveX -= (dx / dist) * force * 32;
                waveY -= (dy / dist) * force * 32;
            }

            p.x = p.baseX + waveX;
            p.y = p.baseY + waveY;

            const rightFactor = Math.min(1, Math.max(0.25, p.x / widthRef));

            ctx.save();
            ctx.translate(p.x, p.y);
            ctx.rotate(p.phase);
            ctx.fillStyle = p.color;
            ctx.globalAlpha = rightFactor * 0.75;
            ctx.beginPath();
            if (typeof ctx.roundRect === 'function') {
                ctx.roundRect(-p.size / 2, -1.6, p.size, 3.2, 2);
            } else {
                ctx.rect(-p.size / 2, -1.6, p.size, 3.2);
            }
            ctx.fill();
            ctx.restore();
        });

        requestAnimationFrame(animateParticles);
    }

    window.addEventListener('resize', resizeCanvas);
    window.addEventListener('load', resizeCanvas);
    resizeCanvas();
    animateParticles();
})();
