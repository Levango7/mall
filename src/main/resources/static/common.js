(function () {
    'use strict';

    const STATUS_TEXT = {
        0: '待支付',
        1: '已支付',
        2: '已发货',
        3: '已完成',
        4: '已取消',
        5: '已退款'
    };

    const basePath = (function () {
        let path = window.location.pathname || '/';
        if (/\.html$/i.test(path)) {
            path = path.substring(0, path.lastIndexOf('/') + 1);
        } else if (!path.endsWith('/')) {
            path += '/';
        }
        return path;
    })();

    const http = axios.create({
        baseURL: basePath + 'api/',
        timeout: 20000,
        withCredentials: true,
        headers: {
            'X-Requested-With': 'XMLHttpRequest'
        }
    });

    let userState;
    let userRequest = null;
    let redirectingToLogin = false;
    let csrfToken = null;
    let csrfRequest = null;

    function ensureCsrfToken(forceRefresh) {
        if (!forceRefresh && csrfToken) {
            return Promise.resolve(csrfToken);
        }
        if (!forceRefresh && csrfRequest) {
            return csrfRequest;
        }
        csrfRequest = api('/user/csrf-token').then(function (data) {
            if (!data || typeof data.token !== 'string' || !data.token) {
                throw new Error('安全令牌获取失败');
            }
            csrfToken = data.token;
            return csrfToken;
        }).finally(function () {
            csrfRequest = null;
        });
        return csrfRequest;
    }

    function createElement(tagName, className, text) {
        const element = document.createElement(tagName);
        if (className) {
            element.className = className;
        }
        if (text !== undefined && text !== null) {
            element.textContent = String(text);
        }
        return element;
    }

    function clearElement(element) {
        if (element) {
            element.textContent = '';
        }
    }

    function appendAll(parent, children) {
        children.forEach(function (child) {
            if (child) {
                parent.appendChild(child);
            }
        });
        return parent;
    }

    function isAuthPage() {
        return /(?:^|\/)(?:login|register)\.html$/i.test(window.location.pathname);
    }

    function currentRelativeUrl() {
        const path = window.location.pathname || '';
        if (!path || /(?:^|\/)(?:login|register)\.html$/i.test(path)) {
            return '';
        }
        return path + (window.location.search || '');
    }

    function loginUrl(includeRedirect) {
        const target = includeRedirect === false ? '' : currentRelativeUrl();
        return basePath + 'login.html' + (target ? '?redirect=' + encodeURIComponent(target) : '');
    }

    function redirectToLogin() {
        if (isAuthPage() || redirectingToLogin) {
            return;
        }
        redirectingToLogin = true;
        userState = null;
        window.location.replace(loginUrl(true));
    }

    function errorMessageForStatus(status) {
        switch (status) {
            case 400:
                return '请求参数不合法，请检查后重试';
            case 401:
                return '登录状态已失效，请重新登录';
            case 403:
                return '没有权限执行此操作';
            case 404:
                return '请求的资源不存在或已不可见';
            case 409:
                return '请求与当前数据状态冲突，请刷新后重试';
            case 500:
                return '系统繁忙，请稍后重试';
            default:
                return '请求失败，请稍后重试';
        }
    }

    function extractErrorMessage(error) {
        if (error.response) {
            const status = error.response.status;
            const body = error.response.data;
            if (body && typeof body === 'object' && typeof body.message === 'string' && body.message.trim()) {
                return body.message.trim();
            }
            if (typeof body === 'string') {
                const text = body.trim();
                if (text && !/^\s*</.test(text) && text.length <= 200) {
                    return text;
                }
            }
            return errorMessageForStatus(status);
        }
        if (error.code === 'ECONNABORTED') {
            return '请求超时，请检查网络后重试';
        }
        if (error.message && /network error/i.test(error.message)) {
            return '网络连接失败，请检查服务是否可用';
        }
        return error.message || '请求失败，请稍后重试';
    }

    function api(path, options) {
        options = options || {};
        const method = (options.method || 'GET').toUpperCase();
        const unsafeMethod = ['POST', 'PUT', 'DELETE', 'PATCH'].indexOf(method) >= 0;
        const skipAuthRedirect = options.skipAuthRedirect === true;

        const sendRequest = function (token) {
            const config = {
                url: String(path).replace(/^\/+/, ''),
                method: method,
                params: options.params,
                data: options.data,
                signal: options.signal,
                timeout: options.timeout,
                headers: {}
            };
            if (token) {
                config.headers['X-CSRF-TOKEN'] = token;
            }
            return http.request(config);
        };

        const requestPromise = unsafeMethod ? ensureCsrfToken().then(sendRequest) : sendRequest(null);
        return requestPromise.then(function (response) {
            const body = response.data;
            if (body && typeof body === 'object' && !Array.isArray(body)
                    && Object.prototype.hasOwnProperty.call(body, 'code')
                    && Object.prototype.hasOwnProperty.call(body, 'data')) {
                return body.data;
            }
            return body;
        }).catch(function (error) {
            if (error.response && error.response.status === 403 && error.response.data
                    && error.response.data.code === 'CSRF_INVALID' && !options.csrfRetried) {
                csrfToken = null;
                return api(path, Object.assign({}, options, { csrfRetried: true }));
            }
            if (axios.isCancel(error)) {
                const cancelError = new Error('请求已取消');
                cancelError.code = 'ERR_CANCELED';
                cancelError.canceled = true;
                cancelError.status = 0;
                throw cancelError;
            }

            if (!error.response) {
                const networkError = new Error(extractErrorMessage(error));
                networkError.status = 0;
                networkError.code = error.code || 'NETWORK_ERROR';
                networkError.cause = error;
                throw networkError;
            }

            const response = error.response;
            const apiError = new Error(extractErrorMessage(error));
            apiError.status = response.status;
            apiError.data = response.data;
            apiError.cause = error;
            if (response.data && typeof response.data === 'object') {
                apiError.code = response.data.code;
            }

            if (response.status === 401 && !skipAuthRedirect) {
                redirectToLogin();
            }
            throw apiError;
        });
    }

    function loadUser(forceRefresh) {
        if (!forceRefresh && userState !== undefined) {
            return Promise.resolve(userState);
        }
        if (!forceRefresh && userRequest) {
            return userRequest;
        }

        userRequest = api('/user/info', { skipAuthRedirect: true }).then(function (data) {
            userState = data && typeof data === 'object' && !Array.isArray(data) ? data : null;
            return userState;
        }).catch(function (error) {
            if (error.status === 401) {
                userState = null;
                return null;
            }
            userState = undefined;
            throw error;
        }).finally(function () {
            userRequest = null;
        });
        return userRequest;
    }

    function renderNavigation(activePage, user) {
        const mount = document.getElementById('siteNav');
        if (!mount) {
            return;
        }
        clearElement(mount);

        const isAdmin = user && Number(user.role) === 1;
        const nav = createElement('nav', 'navbar navbar-light bg-light border-bottom '
            + (isAdmin ? 'navbar-expand-xxl admin-nav' : 'navbar-expand-xl'));
        const container = createElement('div', 'container');
        const brand = createElement('a', 'navbar-brand d-flex align-items-center gap-2 fw-semibold');
        brand.href = 'index.html';
        const brandIcon = createElement('img', 'brand-mark');
        brandIcon.src = 'brand/hean-icon.svg';
        brandIcon.alt = '';
        brandIcon.width = 32;
        brandIcon.height = 32;
        brand.appendChild(brandIcon);
        brand.appendChild(createElement('span', null, '青屿商城'));

        const toggler = createElement('button', 'navbar-toggler');
        toggler.type = 'button';
        toggler.setAttribute('data-bs-toggle', 'collapse');
        toggler.setAttribute('data-bs-target', '#navbarNav');
        toggler.setAttribute('aria-controls', 'navbarNav');
        toggler.setAttribute('aria-expanded', 'false');
        toggler.setAttribute('aria-label', '切换导航');
        toggler.appendChild(createElement('span', 'navbar-toggler-icon'));

        const collapse = createElement('div', 'collapse navbar-collapse');
        collapse.id = 'navbarNav';
        const mainNav = createElement('ul', 'navbar-nav me-auto mb-2 mb-lg-0');
        const links = [
            { key: 'index', href: 'index.html', text: '首页' },
            { key: 'cart', href: 'cart.html', text: '购物车' },
            { key: 'order', href: 'order.html', text: '订单' },
            { key: 'coupon-center', href: 'coupon-center.html', text: '领券中心' }
        ];
        if (user) {
            links.push({ key: 'profile', href: 'profile.html', text: '账号设置' });
            links.push({ key: 'address', href: 'address.html', text: '地址簿' });
            links.push({ key: 'favorites', href: 'favorites.html', text: '收藏夹' });
        }
        if (user && Number(user.role) === 1) {
            links.push({ key: 'admin-dashboard', href: 'admin-dashboard.html', text: '工作台' });
            links.push({ key: 'admin-product', href: 'admin-product.html', text: '商品管理' });
            links.push({ key: 'admin-category', href: 'admin-category.html', text: '分类管理' });
            links.push({ key: 'admin-review', href: 'admin-review.html', text: '评价管理' });
            links.push({ key: 'admin-payment', href: 'admin-payment.html', text: '支付运营' });
            links.push({ key: 'admin-refund', href: 'admin-refund.html', text: '售后工作台' });
            links.push({ key: 'admin-after-sale', href: 'admin-after-sale.html', text: '售后工单' });
            links.push({ key: 'admin-coupon', href: 'admin-coupon.html', text: '优惠券管理' });
        }
        links.forEach(function (item) {
            const li = createElement('li', 'nav-item');
            const link = createElement('a', 'nav-link' + (activePage === item.key ? ' active' : ''), item.text);
            link.href = item.href;
            if (activePage === item.key) {
                link.setAttribute('aria-current', 'page');
            }
            li.appendChild(link);
            mainNav.appendChild(li);
        });

        const accountNav = createElement('ul', 'navbar-nav align-items-lg-center');
        if (user) {
            const userItem = createElement('li', 'nav-item');
            const userText = createElement('span', 'nav-text px-lg-2 py-2 d-inline-flex align-items-center gap-2');
            const username = user.username || '用户';
            const usernameText = createElement('span', 'nav-username', '你好，' + username);
            usernameText.title = username;
            userText.appendChild(usernameText);
            if (Number(user.role) === 1) {
                userText.appendChild(createElement('span', 'badge text-bg-secondary', '管理员'));
            }
            userItem.appendChild(userText);
            accountNav.appendChild(userItem);

            const logoutItem = createElement('li', 'nav-item');
            const logoutButton = createElement('button', 'nav-link btn btn-link', '退出登录');
            logoutButton.type = 'button';
            logoutButton.addEventListener('click', function () {
                setBusy(logoutButton, true, '退出中...');
                api('/user/logout', { method: 'POST' }).then(function () {
                    userState = null;
                    window.location.replace('index.html');
                }).catch(function (error) {
                    setBusy(logoutButton, false);
                    reportError(error);
                });
            });
            logoutItem.appendChild(logoutButton);
            accountNav.appendChild(logoutItem);
        } else {
            const loginItem = createElement('li', 'nav-item');
            const loginLink = createElement('a', 'nav-link' + (activePage === 'login' ? ' active' : ''), '登录');
            loginLink.href = 'login.html';
            loginItem.appendChild(loginLink);

            const registerItem = createElement('li', 'nav-item');
            const registerLink = createElement('a', 'nav-link' + (activePage === 'register' ? ' active' : ''), '注册');
            registerLink.href = 'register.html';
            registerItem.appendChild(registerLink);
            accountNav.appendChild(loginItem);
            accountNav.appendChild(registerItem);
        }

        appendAll(container, [brand, toggler, (function () {
            appendAll(collapse, [mainNav, accountNav]);
            return collapse;
        })()]);
        nav.appendChild(container);
        mount.appendChild(nav);
    }

    async function initNav(activePage) {
        try {
            const user = await loadUser();
            renderNavigation(activePage, user);
            return user;
        } catch (error) {
            renderNavigation(activePage, null);
            throw error;
        }
    }

    async function requireUser(activePage) {
        const user = await initNav(activePage);
        if (user) {
            return user;
        }
        const authError = new Error('请先登录');
        authError.status = 401;
        authError.redirected = true;
        redirectToLogin();
        throw authError;
    }

    function ensureToastContainer() {
        let container = document.getElementById('toastContainer');
        if (!container) {
            container = createElement('div', 'toast-container shop-toast-container');
            container.id = 'toastContainer';
            container.setAttribute('aria-live', 'polite');
            container.setAttribute('aria-atomic', 'false');
            document.body.appendChild(container);
        }
        return container;
    }

    function showMessage(message, type, target) {
        type = type || 'info';
        const alert = createElement('div', 'alert alert-' + type + ' alert-dismissible fade show shop-alert');
        alert.setAttribute('role', 'alert');
        alert.appendChild(createElement('span', 'shop-alert-text', String(message || '')));

        const closeButton = createElement('button', 'btn-close');
        closeButton.type = 'button';
        closeButton.setAttribute('aria-label', '关闭提示');
        closeButton.addEventListener('click', function () {
            alert.remove();
        });
        alert.appendChild(closeButton);

        if (target) {
            if (typeof target === 'string') {
                target = document.querySelector(target);
            }
            if (target) {
                clearElement(target);
                target.appendChild(alert);
            } else {
                ensureToastContainer().appendChild(alert);
            }
        } else {
            ensureToastContainer().appendChild(alert);
        }

        if (type === 'success') {
            window.setTimeout(function () {
                if (alert.isConnected) {
                    alert.remove();
                }
            }, 4000);
        }
        return alert;
    }

    function reportError(error, target) {
        if (!error || error.canceled || error.redirected) {
            return;
        }
        showMessage(error.message || '操作失败，请稍后重试', 'danger', target);
    }

    function clearMessages(target) {
        if (target) {
            if (typeof target === 'string') {
                target = document.querySelector(target);
            }
            clearElement(target);
        }
    }

    function setBusy(button, busy, busyText) {
        if (!button) {
            return;
        }
        if (busy) {
            if (button.dataset.busy === '1') {
                return;
            }
            button.dataset.busy = '1';
            button.dataset.originalText = button.textContent;
            button.dataset.wasDisabled = button.disabled ? '1' : '0';
            button.disabled = true;
            button.setAttribute('aria-busy', 'true');
            if (busyText) {
                button.textContent = busyText;
            }
        } else {
            if (button.dataset.busy !== '1') {
                return;
            }
            button.disabled = button.dataset.wasDisabled === '1';
            button.textContent = button.dataset.originalText || button.textContent;
            button.removeAttribute('aria-busy');
            delete button.dataset.busy;
            delete button.dataset.originalText;
            delete button.dataset.wasDisabled;
        }
    }

    function money(value) {
        const number = Number(value);
        return '¥' + (Number.isFinite(number) ? number.toFixed(2) : '0.00');
    }

    function positiveId(value) {
        const number = Number(value);
        return Number.isSafeInteger(number) && number > 0 ? number : null;
    }

    function parseCartIds() {
        const params = new URLSearchParams(window.location.search);
        const values = params.getAll('cartIds');
        const ids = [];
        const seen = new Set();
        values.forEach(function (value) {
            String(value).split(',').forEach(function (part) {
                const id = positiveId(part.trim());
                if (id !== null && !seen.has(id)) {
                    seen.add(id);
                    ids.push(id);
                }
            });
        });
        return ids;
    }

    function queryOrderId() {
        return positiveId(new URLSearchParams(window.location.search).get('orderId'));
    }

    function safeImageUrl(value) {
        if (!value || typeof value !== 'string' || !value.trim()) {
            return null;
        }
        try {
            const url = new URL(value.trim(), window.location.href);
            if (url.protocol === 'http:' || url.protocol === 'https:') {
                return url.href;
            }
        } catch (error) {
            return null;
        }
        return null;
    }

    function createImageFrame(source, alt, sizeClass) {
        const frame = createElement('div', 'media-frame ' + (sizeClass || ''));
        const fallback = createElement('span', 'media-fallback', '暂无图片');
        const imageUrl = safeImageUrl(source);
        if (imageUrl) {
            const image = document.createElement('img');
            image.className = 'media-image';
            image.alt = alt || '商品图片';
            image.loading = 'lazy';
            image.addEventListener('error', function () {
                image.remove();
                fallback.hidden = false;
            });
            fallback.hidden = true;
            image.src = imageUrl;
            frame.appendChild(image);
        }
        frame.appendChild(fallback);
        return frame;
    }

    function statusText(order) {
        if (order && typeof order.statusText === 'string' && order.statusText.trim()) {
            return order.statusText;
        }
        const status = Number(order && order.status);
        return STATUS_TEXT[status] || '未知状态';
    }

    function createStatusBadge(order) {
        const status = Number(order && order.status);
        const knownStatus = Object.prototype.hasOwnProperty.call(STATUS_TEXT, status);
        return createElement('span', 'status-badge status-' + (knownStatus ? status : 'unknown'), statusText(order));
    }

    function formatDate(value) {
        if (!value) {
            return '';
        }
        let normalized = value;
        if (typeof value === 'string' && /^\d{4}-\d{2}-\d{2} /.test(value)) {
            normalized = value.replace(' ', 'T');
        }
        const date = new Date(normalized);
        if (Number.isNaN(date.getTime())) {
            return String(value);
        }
        return date.toLocaleString('zh-CN', { hour12: false });
    }

    function createIdempotencyKey() {
        if (window.crypto && typeof window.crypto.randomUUID === 'function') {
            return window.crypto.randomUUID();
        }
        let randomPart = '';
        if (window.crypto && typeof window.crypto.getRandomValues === 'function') {
            const bytes = new Uint8Array(16);
            window.crypto.getRandomValues(bytes);
            randomPart = Array.from(bytes, function (byte) {
                return byte.toString(16).padStart(2, '0');
            }).join('');
        } else {
            randomPart = Date.now().toString(36) + '-' + Math.random().toString(36).slice(2)
                + '-' + Math.random().toString(36).slice(2);
        }
        return 'checkout-' + Date.now().toString(36) + '-' + randomPart;
    }

    function applyResponsiveTableLabels() {
        document.querySelectorAll('table.table').forEach(function (table) {
            if (table.classList.contains('order-items-table')) {
                return;
            }
            // 缓存表头并标记已处理行，避免每次列表刷新都重复扫描全部单元格
            let headers = table._responsiveHeaders;
            if (headers === undefined) {
                headers = Array.prototype.map.call(
                    table.querySelectorAll('thead th'),
                    function (header) { return header.textContent.trim(); }
                );
                if (headers.length < 2) {
                    table._responsiveHeaders = false;
                    return;
                }
                table._responsiveHeaders = headers;
                table.classList.add('responsive-cards');
            } else if (headers === false) {
                return;
            }
            table.querySelectorAll('tbody tr').forEach(function (row) {
                if (row.dataset.responsiveApplied === '1') {
                    return;
                }
                const cells = row.querySelectorAll('td');
                if (cells.length >= 2) {
                    Array.prototype.forEach.call(cells, function (cell, index) {
                        const label = headers[index];
                        if (label && !cell.dataset.label) {
                            cell.dataset.label = label;
                        }
                    });
                }
                row.dataset.responsiveApplied = '1';
            });
        });
    }

    let responsiveUiTimer = null;

    function scheduleResponsiveUi() {
        if (responsiveUiTimer) {
            return;
        }
        responsiveUiTimer = window.setTimeout(function () {
            responsiveUiTimer = null;
            applyResponsiveTableLabels();
        }, 80);
    }

    function initResponsiveUi() {
        applyResponsiveTableLabels();
        if (!window.MutationObserver) {
            return;
        }
        new MutationObserver(scheduleResponsiveUi).observe(document.body, {
            childList: true,
            subtree: true
        });
    }

    document.addEventListener('error', function (event) {
        const target = event.target;
        if (!target || target.tagName !== 'IMG' || target.dataset.fallbackApplied === 'true') {
            return;
        }
        if (!target.closest('main')) {
            return;
        }
        target.dataset.fallbackApplied = 'true';
        target.src = basePath + 'images/product-placeholder.svg';
    }, true);

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', initResponsiveUi);
    } else {
        initResponsiveUi();
    }

    window.Shop = {
        api: api,
        loadUser: loadUser,
        initNav: initNav,
        requireUser: requireUser,
        redirectToLogin: redirectToLogin,
        loginUrl: loginUrl,
        showMessage: showMessage,
        reportError: reportError,
        clearMessages: clearMessages,
        setBusy: setBusy,
        el: createElement,
        clear: clearElement,
        appendAll: appendAll,
        money: money,
        positiveId: positiveId,
        parseCartIds: parseCartIds,
        queryOrderId: queryOrderId,
        createImageFrame: createImageFrame,
        createStatusBadge: createStatusBadge,
        statusText: statusText,
        formatDate: formatDate,
        createIdempotencyKey: createIdempotencyKey,
        assetUrl: function (url) {
            const value = url === null || url === undefined ? '' : String(url).trim();
            if (!value) {
                return '';
            }
            if (/^https?:\/\//i.test(value) || value.indexOf('//') === 0) {
                return value;
            }
            return basePath + value.replace(/^\/+/, '');
        },
        resetCsrfToken: function () { csrfToken = null; }
    };
})();
