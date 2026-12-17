// 물탱크 상세 화면의 "실시간 그래프" 스크립트
//
// simulation.js 가 1초마다 새 상태를 받을 때 보내는 'simulation:state' 알림을 듣고, 그때마다 그래프에 점을 하나 추가한다.
// 화면을 새로고침했을 때는 서버가 메모리에 모아 둔 기록(/chart, 5초 간격)으로 지난 부분을 채운다.
(function () {
    'use strict';

    // 화면 문구: 화면(html)이 window.I18N 에 담아 준 선택 언어의 문구를 쓰고, 없으면 두 번째 값(한국어 기본값)을 쓴다
    // 문구 안의 {0}, {1} 자리는 뒤에 넘긴 값으로 채운다. 예) t('js.time.minSec', '{0}분 {1}초', 3, '05')
    function t(key, fallback) {
        const args = Array.prototype.slice.call(arguments, 2);
        const text = (window.I18N && window.I18N[key.replace(/^js\./, '')]) || fallback;
        return text.replace(/\{(\d+)\}/g, function (m, i) { return args[Number(i)] !== undefined ? args[Number(i)] : m; });
    }

    const area = document.getElementById('live-chart-area');
    if (!area || typeof Chart === 'undefined') {
        return; // 그래프 영역이 없거나 Chart.js 를 못 불러왔으면 그래프만 포기한다 (다른 기능은 그대로 동작)
    }

    const ORANGE = '#b35900'; // ON/OFF
    const BLUE = '#0a58ca';   // PID
    const GRAY = '#6c757d';   // 목표선, 유출량
    // 직전 점과 이만큼(초) 넘게 벌어졌으면 "점이 빠졌다"고 보고 서버 기록으로 다시 채운다
    // 브라우저는 다른 탭에 있는 화면의 타이머를 늦추므로 1초마다 오던 조회가 몇십 초씩 건너뛸 수 있고,
    // 배속(x10, x30)으로 실행하면 조회 한 번에 시뮬레이션 시간이 10초, 30초씩 흐르기 때문이다
    const GAP_SECONDS = 5.5;
    const MAX_POINTS = 900;   // 화면에 유지할 최대 점 개수 (1초에 1개 = 최근 15분). 넘으면 오래된 것부터 지운다

    const note = document.getElementById('live-chart-note');

    // 점 데이터 (x = 경과 시간(초))
    //   past : 새로고침 전에 쌓였던 부분 (서버 기록, 5초 간격)
    //   live : 이 화면이 열린 뒤 1초마다 받은 부분
    let past = [];
    let live = [];

    let wasRunning = false;     // 직전 상태가 실행 중이었는지
    let lastElapsed = -1;       // 마지막으로 받은 경과 시간 (새 시작을 알아채는 데 쓴다)
    let backfillRequested = false;
    let resyncing = false;      // 서버 기록을 다시 가져오는 중인지 (겹쳐서 요청하지 않으려고)

    const levelChart = makeChart('live-level-chart', [
        series(t('js.chart.onoffLevel', 'ON/OFF 수위'), ORANGE, false, false),
        series(t('js.chart.pidLevel', 'PID 수위'), BLUE, false, false),
        series(t('js.chart.targetLevel', '목표 수위'), GRAY, true, true)
    ], t('js.chart.levelAxis', '수위 (L)'));
    const inflowChart = makeChart('live-inflow-chart', [
        series(t('js.chart.onoffInflow', 'ON/OFF 유입량'), ORANGE, false, false),
        series(t('js.chart.pidInflow', 'PID 유입량'), BLUE, false, false),
        series(t('js.chart.outflow', '유출량'), GRAY, true, false)
    ], t('js.chart.flowAxis', '유량 (L/min)'));

    document.addEventListener('simulation:state', function (event) {
        onState(event.detail);
    });

    function onState(state) {
        if (!state.running) {
            if (wasRunning) {
                note.textContent = t('js.live.ended', '시뮬레이션이 종료되었습니다. 다시 시작하면 그래프가 새로 시작됩니다.');
            }
            wasRunning = false;
            return;
        }

        const elapsed = Number(state.elapsedSeconds);
        const hadGap = wasRunning && lastElapsed >= 0 && (elapsed - lastElapsed) > GAP_SECONDS;

        // 새로 시작했다: 직전에 멈춰 있었거나, 경과 시간이 거꾸로 갔다 -> 지난 그래프를 지우고 처음부터
        if (!wasRunning || elapsed < lastElapsed) {
            past = [];
            live = [];
            backfillRequested = false;
            // 시작한 지 2초가 넘은 상태로 화면이 처음 열렸다면 "새로고침"이다. 지난 기록을 서버에서 가져온다
            if (elapsed > 2 && !backfillRequested) {
                backfillRequested = true;
                loadBackfill();
            }
        }
        wasRunning = true;
        note.textContent = t('js.live.running', '실행 중 - 1초마다 갱신됩니다.');

        // 같은 경과 시간의 점을 두 번 넣지 않는다 (같은 상태가 두 번 도착해도 점은 한 번만)
        if (elapsed > lastElapsed || live.length === 0) {
            live.push({
                elapsedSec: elapsed,
                targetLevel: state.targetLevel,
                onoffLevel: state.onOff.level,
                pidLevel: state.pid.level,
                onoffInflow: state.onOff.inflow,
                pidInflow: state.pid.inflow,
                outflow: state.outflowLpm
            });
            if (live.length > MAX_POINTS) {
                live.shift();
            }
        }
        lastElapsed = elapsed;
        redraw();
        if (hadGap) {
            resync(); // 빠진 구간을 서버 기록(5초 간격)으로 메운다
        }
    }

    // 점이 빠진 구간을 서버 기록으로 메운다
    //   서버 기록(past)이 지금 가까이까지 있으므로, live 에서는 그 뒤에 새로 받은 점만 남긴다
    async function resync() {
        if (resyncing) {
            return;
        }
        resyncing = true;
        try {
            const response = await fetch('/api/tanks/' + encodeURIComponent(area.dataset.tankId) + '/simulation/chart');
            if (!response.ok) {
                return;
            }
            const data = await response.json();
            const serverPoints = data.history || [];
            if (serverPoints.length > 0) {
                past = serverPoints;
                const lastServer = serverPoints[serverPoints.length - 1].elapsedSec;
                live = live.filter(function (p) { return p.elapsedSec > lastServer; });
                redraw();
            }
        } catch (e) {
            // 무시: 다음에 다시 시도한다
        } finally {
            resyncing = false;
        }
    }

    // 서버에 쌓인 지난 기록으로 앞부분을 채운다
    async function loadBackfill() {
        try {
            const response = await fetch('/api/tanks/' + encodeURIComponent(area.dataset.tankId) + '/simulation/chart');
            if (!response.ok) {
                return; // 못 가져와도 그래프는 지금부터 그려진다
            }
            const data = await response.json();
            past = data.history || [];
            redraw();
        } catch (e) {
            // 무시: 지난 부분이 비어 있을 뿐이다
        }
    }

    // 두 데이터를 합쳐 그래프에 넣는다. 서버 기록 중 "live 가 시작된 시각 이후"의 점은 live 가 더 촘촘하므로 쓰지 않는다
    function redraw() {
        const firstLive = live.length > 0 ? live[0].elapsedSec : Infinity;
        const merged = past.filter(function (p) { return p.elapsedSec < firstLive; }).concat(live);

        fill(levelChart, merged, ['onoffLevel', 'pidLevel', 'targetLevel']);
        fill(inflowChart, merged, ['onoffInflow', 'pidInflow', 'outflow']);
    }

    function fill(chart, rows, keys) {
        keys.forEach(function (key, i) {
            chart.data.datasets[i].data = rows.map(function (r) { return { x: r.elapsedSec, y: r[key] }; });
        });
        chart.update('none'); // 'none' : 애니메이션 없이 바로 갱신 (1초마다 갱신해도 부드럽게)
    }

    function series(label, color, dashed, stepped) {
        return {
            label: label, data: [], borderColor: color, backgroundColor: color,
            borderWidth: 2, pointRadius: 0, tension: 0,
            borderDash: dashed ? [6, 4] : [], stepped: stepped
        };
    }

    function makeChart(canvasId, datasets, yTitle) {
        return new Chart(document.getElementById(canvasId), {
            type: 'line',
            data: { datasets: datasets },
            options: {
                responsive: true,
                maintainAspectRatio: false,
                animation: false,
                interaction: { mode: 'index', intersect: false },
                scales: {
                    x: { type: 'linear', title: { display: true, text: t('js.chart.timeAxis', '경과 시간 (초)') } },
                    y: { title: { display: true, text: yTitle } }
                }
            }
        });
    }
})();
