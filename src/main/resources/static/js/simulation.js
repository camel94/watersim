// 물탱크 상세 화면의 시뮬레이션 스크립트
//   1) 1초마다 서버에 현재 상태를 물어보고(폴링) 화면의 숫자를 갱신한다
//   2) START / STOP 버튼을 누르면 서버에 요청을 보내고 결과를 화면에 반영한다
//   3) 수도 버튼으로 수도를 켜고 끄고, 목표 수위를 바꾼다
//
// (function () { ... })(); 로 전체를 감싼 이유: 이 안의 변수가 다른 스크립트와 섞이지 않게 하려고
(function () {
    'use strict'; // 실수로 선언하지 않은 변수를 쓰면 오류로 알려 주는 엄격 모드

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

    // ---------- 준비: 어느 물탱크인지, 화면의 어떤 부분을 바꿀지 찾아 둔다 ----------

    const root = document.getElementById('sim-root');
    if (!root) {
        return; // 시뮬레이션 영역이 없는 화면이면 아무것도 하지 않는다
    }

    // html 의 data-tank-id="3" 은 JavaScript 에서 root.dataset.tankId 로 읽는다
    const tankId = root.dataset.tankId;
    const baseUrl = '/api/tanks/' + tankId + '/simulation';

    // <meta name="_csrf" content="..."> 에 서버가 넣어 둔 보안 토큰
    const csrfToken = metaContent('_csrf');
    const csrfHeader = metaContent('_csrf_header');

    // 화면에서 값을 바꿀 부분들. id 로 한 번만 찾아서 저장해 두고 계속 쓴다
    const el = {
        status: document.getElementById('sim-status'),
        elapsed: document.getElementById('sim-elapsed'),
        start: document.getElementById('sim-start'),
        stop: document.getElementById('sim-stop'),
        speed: document.getElementById('sim-speed'),
        outflow: document.getElementById('sim-outflow'),
        target: document.getElementById('sim-target'),
        pump: document.getElementById('sim-pump'),
        outlets: document.getElementById('sim-outlets'),
        targetForm: document.getElementById('sim-target-form'),
        targetInput: document.getElementById('sim-target-input'),
        targetApply: document.getElementById('sim-target-apply'),
        error: document.getElementById('sim-error'),
        errorText: document.getElementById('sim-error-text'),
        errorClose: document.getElementById('sim-error-close'),
        onoffBar: document.getElementById('onoff-bar'),
        onoffLevel: document.getElementById('onoff-level'),
        onoffError: document.getElementById('onoff-error'),
        onoffInflow: document.getElementById('onoff-inflow'),
        onoffPump: document.getElementById('onoff-pump'),
        onoffLimits: document.getElementById('onoff-limits'),
        pidBar: document.getElementById('pid-bar'),
        pidLevel: document.getElementById('pid-level'),
        pidError: document.getElementById('pid-error'),
        pidInflow: document.getElementById('pid-inflow'),
        pidState: document.getElementById('pid-state')
    };

    // 성능 지표를 보여 줄 칸들 (ON/OFF 카드와 PID 카드에 같은 모양으로 있다)
    const onoffMetricEls = metricEls('onoff');
    const pidMetricEls = metricEls('pid');

    function metricEls(prefix) {
        return {
            mae: document.getElementById(prefix + '-mae'),
            reach: document.getElementById(prefix + '-reach'),
            maxDev: document.getElementById(prefix + '-maxdev'),
            starts: document.getElementById(prefix + '-starts'),
            total: document.getElementById(prefix + '-total')
        };
    }

    // 수도 번호(문자열) -> 그 수도의 버튼. 버튼은 한 번만 만들고 계속 재사용한다 (renderOutlets 참고)
    const outletButtons = new Map();

    const ERROR_DISPLAY_MS = 8000; // 조작/입력 오류 메시지를 화면에 보여 주는 시간 (읽을 시간을 준다)
    let errorTimer = null;          // 오류 메시지를 자동으로 숨기는 타이머
    let errorFromPolling = false;   // 지금 보이는 메시지가 "1초마다 하는 조회"의 실패 때문인지

    let lastState = null;  // 마지막으로 받은 상태 (버튼 활성/비활성을 다시 계산할 때 쓴다)
    let busy = false;      // START/STOP 요청을 보내는 중인지 (중복 클릭 방지)
    let actionCount = 0;   // 사용자가 버튼을 누른 횟수 (조작과 겹친 "낡은 조회 결과"를 버리기 위해 센다)

    // ---------- 서버에 요청 보내기 ----------

    // 요청이 실패했을 때 던지는 오류. 메시지와 함께 HTTP 상태 코드(status)를 담는다
    class ApiError extends Error {
        constructor(status, message) {
            super(message);
            this.status = status;
        }
    }

    // 서버 API 를 호출하고, 성공하면 JSON 을 객체로 바꿔 돌려준다. 실패하면 ApiError 를 던진다
    //
    // async / await : 서버 응답을 "기다렸다가" 다음 줄을 실행하게 해 준다
    //   fetch() 는 요청을 보내고 약속(Promise)을 돌려주는데, await 를 붙이면 응답이 올 때까지 이 함수만 잠시 멈춘다
    //   (그동안 화면 전체가 멈추지는 않는다)
    async function api(method, path) {
        const headers = {};
        if (method !== 'GET' && csrfHeader && csrfToken) {
            headers[csrfHeader] = csrfToken; // 데이터를 바꾸는 요청(POST)에는 보안 토큰을 같이 보낸다
        }

        let response;
        try {
            response = await fetch(baseUrl + path, { method: method, headers: headers });
        } catch (e) {
            throw new ApiError(0, t('js.err.noServer', '서버에 연결할 수 없습니다.')); // 서버가 꺼졌거나 네트워크가 끊김
        }

        if (response.status === 401) {
            window.location.href = '/login'; // 로그인이 풀렸으면 로그인 화면으로 보낸다
            throw new ApiError(401, t('js.err.loginRequired', '로그인이 필요합니다.'));
        }

        let body = null;
        try {
            body = await response.json();
        } catch (e) {
            // JSON 이 아닌 응답이면 body 는 null 로 둔다
        }

        if (!response.ok) { // 200번대가 아니면 실패
            let message;
            if (response.status === 403) {
                message = t('js.err.csrf', '보안 토큰이 만료되었습니다. 페이지를 새로고침해 주세요.');
            } else if (body && body.message) {
                message = body.message; // 서버가 보낸 메시지 (ApiExceptionHandler 의 message)
            } else {
                message = t('js.err.requestFailed', '요청을 처리하지 못했습니다. ({0})', response.status);
            }
            throw new ApiError(response.status, message);
        }
        return body;
    }

    // ---------- 화면 그리기 ----------

    // 화면 전체를 그린다
    // (START / STOP 직후, 그리고 조회하는 동안 아무 조작도 없었던 정상적인 1초 조회에서 쓴다)
    function render(state) {
        renderControls(state);
        renderNumbers(state);
    }

    // 화면에서 "조작"과 관련된 부분: 실행 상태, 총 유출량, 목표 수위, 수도 버튼, 입력칸, 버튼 활성/비활성
    // 수도나 목표 수위를 바꾸는 요청의 응답은 이 부분만 바로 그린다
    function renderControls(state) {
        lastState = state;

        el.status.textContent = state.running ? t('js.running', '실행 중') : t('js.stopped', '정지');
        // 배속으로 실행 중이면 상태 옆에 "×10 배속" 을 덧붙이고, 선택 상자도 그 값으로 맞춘다 (새로고침해도 보이도록)
        if (state.running && state.speed > 1) {
            el.status.textContent += ' ' + t('js.speed.badge', '×{0} 배속', state.speed);
        }
        if (state.running && el.speed) {
            el.speed.value = String(state.speed || 1);
        }
        el.status.className = 'badge ' + (state.running ? 'bg-success' : 'bg-secondary');
        el.outflow.textContent = fmt(state.outflowLpm);
        el.target.textContent = fmt(state.targetLevel);
        el.pump.textContent = fmt(state.maxPumpFlowLpm);

        renderOutlets(state.outlets);
        syncTargetInput(state);
        updateButtons();
    }

    // "계속 변하는 숫자" 부분: 경과 시간, ON/OFF 와 PID 의 수위, 오차, 유입량, 막대
    // 이 숫자들은 1초마다 오는 조회 결과로 갱신한다. 그래서 버튼을 얼마나 눌러도 숫자가 바뀌는 속도(초당 1번)는 같다
    function renderNumbers(state) {
        // 그래프 스크립트(simulation-live-chart.js)에게 "새 상태가 왔다"고 알린다.
        // CustomEvent : 직접 만든 이름('simulation:state')의 알림. 받는 쪽은 document.addEventListener 로 듣는다.
        // 이렇게 하면 이 파일이 그래프 코드를 몰라도 되고, 그래프 파일이 없어도 이 화면은 그대로 동작한다
        document.dispatchEvent(new CustomEvent('simulation:state', { detail: state }));

        el.elapsed.textContent = formatTime(state.elapsedSeconds);

        el.onoffLevel.textContent = fmt(state.onOff.level);
        el.onoffError.textContent = fmt(state.onOff.error);
        el.onoffInflow.textContent = fmt(state.onOff.inflow);
        el.onoffPump.textContent = state.onOff.pumpOn ? 'ON' : 'OFF';
        el.onoffLimits.textContent = fmt(state.onOff.lowerLimit) + ' ~ ' + fmt(state.onOff.upperLimit);
        el.onoffBar.style.width = percent(state.onOff.level, state.capacity) + '%';

        el.pidLevel.textContent = fmt(state.pid.level);
        el.pidError.textContent = fmt(state.pid.error);
        el.pidInflow.textContent = fmt(state.pid.inflow);
        el.pidState.textContent = state.pid.inflow > 0 ? t('js.pid.active', '조절 중') : t('js.pid.idle', '정지 (유입 0)');
        el.pidBar.style.width = percent(state.pid.level, state.capacity) + '%';

        renderMetrics(onoffMetricEls, state.onOff.metrics);
        renderMetrics(pidMetricEls, state.pid.metrics);
    }

    // 성능 지표를 그린다
    //   reachSeconds 가 null 이면 아직 목표 수위에 닿지 못한 것이다 (도달 시간과 도달 후 최대 편차는 아직 알 수 없다)
    function renderMetrics(target, metrics) {
        target.mae.textContent = Number(metrics.meanAbsError).toFixed(2);
        target.reach.textContent = metrics.reachSeconds === null ? t('js.reach.none', '아직 닿지 않음') : formatTime(metrics.reachSeconds);
        target.maxDev.textContent = metrics.reachSeconds === null ? '-' : Number(metrics.maxDeviation).toFixed(2);
        target.starts.textContent = String(metrics.pumpStarts);
        target.total.textContent = fmt(metrics.totalInflowLiters);
    }

    // 수도마다 버튼을 하나씩 두고 "샤워 10 L/min · ON" 처럼 보여 준다
    //
    // 중요: 버튼을 1초마다 지우고 다시 만들면 안 된다.
    //   마우스를 누른 순간부터 떼는 순간 사이(약 0.1초)에 버튼이 교체되면, 새 버튼은 "눌린 적이 없는" 버튼이라
    //   클릭이 사라진다. 그래서 버튼은 처음에 한 번만 만들고, 이후에는 글자와 색만 바꾼다
    function renderOutlets(outlets) {
        const ids = outlets.map(function (o) { return String(o.outletId); });
        const sameList = ids.length === outletButtons.size && ids.every(function (id) { return outletButtons.has(id); });

        if (!sameList) { // 처음이거나 수도 목록이 달라졌을 때만 버튼을 새로 만든다
            el.outlets.replaceChildren();
            outletButtons.clear();
            for (const outlet of outlets) {
                const button = document.createElement('button');
                button.type = 'button';
                button.addEventListener('click', function () {
                    toggleOutlet(outlet.outletId);
                });
                el.outlets.appendChild(button);
                outletButtons.set(String(outlet.outletId), button);
            }
        }

        for (const outlet of outlets) {
            const button = outletButtons.get(String(outlet.outletId));
            button.className = 'btn btn-sm ' + (outlet.on ? 'btn-primary' : 'btn-outline-secondary');
            // textContent 로 넣는 것이 중요하다.
            // 수도 이름은 사용자가 입력한 값인데, innerHTML 로 넣으면 이름에 html 코드를 넣어서
            // 다른 사람의 화면에서 스크립트를 실행시키는 공격(XSS)이 가능해진다.
            // textContent 는 무엇이 들어 있든 "글자"로만 보여 준다
            button.textContent = outletName(outlet.name) + ' ' + outlet.flowRate + ' L/min · ' + (outlet.on ? 'ON' : 'OFF');
            button.setAttribute('aria-pressed', String(outlet.on)); // 화면 낭독기에게 "눌린 상태"를 알려 준다
        }
    }

    // 목표 수위 입력칸을 서버의 현재 목표 수위와 맞춘다
    // 사용자가 입력칸에 글자를 치는 중(포커스가 있는 중)에는 건드리지 않는다. 그렇지 않으면 1초마다 입력한 글자가 지워진다
    function syncTargetInput(state) {
        el.targetInput.max = state.capacity;
        if (document.activeElement !== el.targetInput) {
            el.targetInput.value = state.targetLevel;
        }
    }

    // 상태에 따라 START / STOP 버튼을 켜고 끈다
    function updateButtons() {
        const running = lastState !== null && lastState.running;
        el.start.disabled = busy || lastState === null || running; // 실행 중이거나 요청 중이면 START 불가
        el.stop.disabled = busy || !running;                       // 실행 중이 아니거나 요청 중이면 STOP 불가
        if (el.speed) {
            el.speed.disabled = busy || running;                   // 배속은 시작할 때만 고른다
        }

        // 수도 버튼과 목표 수위 변경은 "실행 중"일 때만 쓸 수 있다
        for (const button of outletButtons.values()) {
            button.disabled = busy || !running;
        }
        el.targetInput.disabled = !running;       // 입력칸은 요청 중에도 잠그지 않는다 (입력하던 글자와 포커스가 사라지지 않게)
        el.targetApply.disabled = busy || !running;
    }

    // 오류 메시지를 보여 준다
    //   fromPolling = true  : 1초마다 하는 조회가 실패했을 때. 조회가 다시 성공하면 저절로 사라진다
    //   fromPolling = false : 사용자가 한 조작이나 입력이 거부되었을 때. 읽을 시간을 주려고
    //                         다음 조회가 성공해도 사라지지 않고, 8초 뒤에 사라진다 (또는 X 버튼으로 닫는다)
    function showError(message, fromPolling) {
        clearTimeout(errorTimer);          // 이전 메시지의 "자동 숨기기" 예약은 취소한다
        errorTimer = null;
        errorFromPolling = fromPolling;
        el.errorText.textContent = message;
        el.error.classList.remove('d-none');
        if (!fromPolling) {
            errorTimer = setTimeout(hideError, ERROR_DISPLAY_MS);
        }
    }

    function hideError() {
        clearTimeout(errorTimer);
        errorTimer = null;
        errorFromPolling = false;
        el.error.classList.add('d-none');
    }

    // ---------- 보여 줄 형태로 바꾸는 도우미 ----------

    // 소수 첫째 자리까지 (예: 693.2654 -> "693.3")
    function fmt(value) {
        return Number(value).toFixed(1);
    }

    // 초 -> "mm:ss" (1시간이 넘으면 "h:mm:ss")
    function formatTime(totalSeconds) {
        const total = Math.floor(totalSeconds);
        const hours = Math.floor(total / 3600);
        const minutes = Math.floor((total % 3600) / 60);
        const seconds = total % 60;
        const mm = String(minutes).padStart(2, '0');
        const ss = String(seconds).padStart(2, '0');
        return hours > 0 ? hours + ':' + mm + ':' + ss : mm + ':' + ss;
    }

    // 수위가 용량의 몇 %인지 (0 ~ 100 으로 제한). 막대 그래프의 너비에 쓴다
    function percent(level, capacity) {
        return Math.max(0, Math.min(100, (level / capacity) * 100)).toFixed(1);
    }

    function metaContent(name) {
        const meta = document.querySelector('meta[name="' + name + '"]');
        return meta ? meta.content : null;
    }

    // ---------- 버튼 동작 ----------

    // START / STOP 처럼 "서버에 요청을 보내고, 결과로 화면을 바꾸는" 동작
    // renderResult : 응답으로 화면을 그리는 함수. START/STOP 은 전체(render), 수도/목표 수위는 조작 부분만(renderControls)
    async function runAction(path, renderResult) {
        busy = true;
        actionCount++;          // 조작이 시작되었다 (이 시점 이전에 보낸 조회 결과는 낡은 것이 된다)
        updateButtons();        // 요청이 끝날 때까지 버튼을 눌러지지 않게 한다
        try {
            renderResult(await api('POST', path));
            hideError();
        } catch (e) {
            showError(e.message, false);
        } finally {
            busy = false;       // finally : 성공하든 실패하든 반드시 실행된다
            actionCount++;
            updateButtons();
        }
    }

    // 수도 버튼을 눌렀을 때: 지금 화면에 보이는 상태의 반대로 바꾸라고 서버에 요청한다
    // 서버에는 "토글"이 아니라 "켜라/꺼라"(on=true/false)를 보낸다
    function toggleOutlet(outletId) {
        if (lastState === null || !lastState.running || busy) {
            return;
        }
        const outlet = lastState.outlets.find(function (o) { return o.outletId === outletId; });
        if (!outlet) {
            return;
        }
        runAction('/outlets/' + encodeURIComponent(outletId) + '?on=' + (!outlet.on), renderControls);
    }

    // 목표 수위 [적용]: 입력값을 검사한 뒤 서버에 보낸다
    function applyTarget() {
        if (lastState === null || !lastState.running || busy) {
            return;
        }
        const text = el.targetInput.value.trim();
        const value = Number(text);
        // 서버도 같은 검사를 하지만(0 ~ 용량), 잘못된 값은 서버까지 가기 전에 바로 알려 준다
        if (text === '' || !Number.isInteger(value) || value < 0 || value > lastState.capacity) {
            showError(t('js.target.invalid', '목표 수위는 0 ~ {0} 사이의 정수로 입력해 주세요.', lastState.capacity), false);
            return;
        }
        runAction('/target-level?targetLevel=' + value, renderControls);
    }

    el.start.addEventListener('click', function () {
        runAction('/start?speed=' + encodeURIComponent(el.speed ? el.speed.value : '1'), render);
    });
    el.stop.addEventListener('click', function () {
        runAction('/stop', render);
    });
    el.errorClose.addEventListener('click', hideError);
    el.targetForm.addEventListener('submit', function (event) {
        event.preventDefault(); // form 의 기본 동작(페이지 이동)을 막고, 우리가 만든 fetch 로 보낸다
        applyTarget();
    });

    // ---------- 1초마다 상태 조회 (폴링) ----------

    async function pollOnce() {
        const actionCountAtStart = actionCount;
        const state = await api('GET', '/state');

        if (actionCountAtStart === actionCount && !busy) {
            render(state); // 조회하는 동안 조작이 없었다 -> 전부 최신이다
        } else if (lastState !== null && state.running === lastState.running) {
            // 조회하는 동안 사용자가 조작했다 -> 수도/목표 수위 같은 "조작 부분"은 조작 이전 값일 수 있어서 버린다.
            // 하지만 경과 시간, 수위, 유입량 숫자는 같은 실행 구간의 값이니 계속 갱신한다.
            // (조작이 잦을 때 이 조회 결과를 통째로 버리면, 연타하는 동안 숫자가 멈췄다가
            //  연타를 멈추면 한꺼번에 오르는 것처럼 보인다)
            renderNumbers(state);
        }
        // 실행 여부(running)가 다르면 START/STOP 과 겹친 낡은 결과라서 통째로 버린다

        if (errorFromPolling) {
            hideError(); // 조회 실패로 띄웠던 메시지는 조회가 다시 성공하면 지운다
        }
    }

    // setInterval 대신 "끝나면 1초 뒤에 다시"로 이어 간다 (setTimeout).
    // setInterval 은 서버 응답이 느릴 때 요청이 겹쳐서 쌓일 수 있지만, 이 방식은 한 번에 하나만 보낸다
    async function pollLoop() {
        try {
            await pollOnce();
        } catch (e) {
            showError(e.message, true);
            if (e.status === 401 || e.status === 404) {
                return; // 로그인이 풀렸거나 물탱크가 없으면 계속 물어봐도 소용없으니 멈춘다
            }
        }
        setTimeout(pollLoop, 1000);
    }

    pollLoop(); // 화면이 열리자마자 한 번 시작한다
})();
