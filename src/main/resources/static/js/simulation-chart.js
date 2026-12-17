// 시뮬레이션 이력 상세 화면의 그래프 스크립트
// 화면이 열리면 /api/simulations/{id}/chart 에서 기록을 받아 Chart.js 로 그래프 2개와 수도 사용 표를 그린다.
// 글자를 화면에 넣을 때는 textContent 만 쓴다 (서버에서 온 글자를 html 로 해석하지 않아 안전하다)
(function () {
    'use strict';

    // 화면 문구: 화면(html)이 window.I18N 에 담아 준 선택 언어의 문구를 쓰고, 없으면 두 번째 값(한국어 기본값)을 쓴다
    // 문구 안의 {0}, {1} 자리는 뒤에 넘긴 값으로 채운다. 예) t('js.time.minSec', '{0}분 {1}초', 3, '05')
    function t(key, fallback) {
        const args = Array.prototype.slice.call(arguments, 2);
        const text = (window.I18N && window.I18N[key.replace(/^js\./, '')]) || fallback;
        return text.replace(/\{(\d+)\}/g, function (m, i) { return args[Number(i)] !== undefined ? args[Number(i)] : m; });
    }

    // 기본으로 만들어지는 수도 4개의 이름은 DB 에 한국어로 저장되어 있으므로, 화면에 보일 때 선택한 언어로 바꾼다
    // (사용자가 이름을 바꾸는 기능은 없다. 목록에 없는 이름은 저장된 그대로 보여 준다)
    const OUTLET_KEYS = { '샤워': 'shower', '설거지': 'dishes', '세차': 'carwash', '세탁기': 'laundry' };
    function outletName(name) {
        const key = OUTLET_KEYS[name];
        return key ? t('js.outlet.' + key, name) : name;
    }

    const area = document.getElementById('chart-area');
    if (!area) {
        return; // 실행 중인 시뮬레이션처럼 그래프 영역이 없는 화면
    }

    const ORANGE = '#b35900'; // ON/OFF
    const BLUE = '#0a58ca';   // PID
    const GRAY = '#6c757d';   // 목표선, 유출량

    const message = document.getElementById('chart-message');

    load();

    async function load() {
        try {
            const response = await fetch('/api/simulations/' + encodeURIComponent(area.dataset.simulationId) + '/chart');
            if (!response.ok) {
                throw new Error('status ' + response.status);
            }
            const data = await response.json();
            render(data);
        } catch (e) {
            message.className = 'alert alert-danger';
            message.textContent = t('js.hist.loadFail', '그래프 데이터를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.');
        }
    }

    function render(data) {
        if (!data.history || data.history.length === 0) {
            message.textContent = t('js.hist.noData', '저장된 상태 기록이 없어 그래프를 그릴 수 없습니다.');
            return;
        }
        message.hidden = true;

        drawLevelChart(data.history);
        drawInflowChart(data.history);
        drawEvents(data.events || []);
    }

    // history 의 한 항목에서 (경과 시간, 값) 점 목록을 만든다
    function points(history, key) {
        return history.map(function (h) { return { x: h.elapsedSec, y: h[key] }; });
    }

    function drawLevelChart(history) {
        document.getElementById('level-card').hidden = false;
        new Chart(document.getElementById('level-chart'), {
            type: 'line',
            data: {
                datasets: [
                    dataset(t('js.chart.onoffLevel', 'ON/OFF 수위'), points(history, 'onoffLevel'), ORANGE, false),
                    dataset(t('js.chart.pidLevel', 'PID 수위'), points(history, 'pidLevel'), BLUE, false),
                    // stepped : 목표 수위는 도중에 바뀔 수 있어서 계단 모양으로 그린다
                    Object.assign(dataset(t('js.chart.targetLevel', '목표 수위'), points(history, 'targetLevel'), GRAY, true), { stepped: true })
                ]
            },
            options: options(t('js.chart.levelAxis', '수위 (L)'))
        });
    }

    function drawInflowChart(history) {
        document.getElementById('inflow-card').hidden = false;
        new Chart(document.getElementById('inflow-chart'), {
            type: 'line',
            data: {
                datasets: [
                    dataset(t('js.chart.onoffInflow', 'ON/OFF 유입량'), points(history, 'onoffInflow'), ORANGE, false),
                    dataset(t('js.chart.pidInflow', 'PID 유입량'), points(history, 'pidInflow'), BLUE, false),
                    dataset(t('js.chart.outflow', '유출량'), points(history, 'outflow'), GRAY, true)
                ]
            },
            options: options(t('js.chart.flowAxis', '유량 (L/min)'))
        });
    }

    function dataset(label, data, color, dashed) {
        return {
            label: label,
            data: data,
            borderColor: color,
            backgroundColor: color,
            borderWidth: 2,
            pointRadius: 0,       // 점은 숨기고 선만 그린다 (기록이 많아도 깔끔하게)
            tension: 0,
            borderDash: dashed ? [6, 4] : []
        };
    }

    function options(yTitle) {
        return {
            responsive: true,
            maintainAspectRatio: false,
            animation: false,
            interaction: { mode: 'index', intersect: false },
            scales: {
                x: { type: 'linear', title: { display: true, text: t('js.chart.timeAxis', '경과 시간 (초)') } },
                y: { title: { display: true, text: yTitle } }
            }
        };
    }

    function drawEvents(events) {
        if (events.length === 0) {
            return; // 수도를 한 번도 켜지 않았으면 표를 보여 주지 않는다
        }
        document.getElementById('events-card').hidden = false;
        const body = document.getElementById('events-body');
        for (const e of events) {
            const tr = document.createElement('tr');
            tr.appendChild(cell(formatTime(e.elapsedSec)));
            tr.appendChild(cell(outletName(e.outletName)));
            tr.appendChild(cell(e.action === 'ON' ? t('js.event.on', '켬') : t('js.event.off', '끔')));
            body.appendChild(tr);
        }
    }

    function cell(text) {
        const td = document.createElement('td');
        td.textContent = text;
        return td;
    }

    function formatTime(totalSeconds) {
        const total = Math.round(totalSeconds);
        const minutes = Math.floor(total / 60);
        const seconds = total % 60;
        return t('js.time.minSec', '{0}분 {1}초', minutes, String(seconds).padStart(2, '0'));
    }
})();
