#!/usr/bin/env node
'use strict';

/**
 * 青屿商城多页面布局巡检脚本。
 * 匿名、普通用户、管理员三种登录态分别巡检页面在多个视口宽度下的布局问题：
 * 横向溢出、可点击控件重叠、未包裹表格溢出、控制台/网络错误与意外跳转。
 *
 * 用法示例：
 *   node .trae/skills/ecommerce-ui-audit/scripts/audit-layout.js \
 *     --base-url http://localhost:18091/ecommerce --admin-password LayoutCheck123
 */

const fs = require('fs');
const path = require('path');

const DEFAULT_BASE_URL = 'http://localhost:18091/ecommerce';
const DEFAULT_WIDTHS = '320,375,768,1280,1400';
const DEFAULT_HEIGHT = 900;
const DEFAULT_OUT_DIR = path.join('target', 'ui-audit');
const DEFAULT_PUPPETEER_PATH = 'E:/dev-data/npm-global/node_modules/puppeteer-core';
const DEFAULT_CHROME_PATH = 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const AUTO_USER_PASSWORD = 'AuditPass123';

/** 巡检页面清单：新增页面时在这里追加 */
const PAGES = [
    { key: 'index', role: 'anon', path: () => 'index.html' },
    { key: 'login', role: 'anon', path: () => 'login.html' },
    { key: 'register', role: 'anon', path: () => 'register.html' },
    { key: 'product-detail', role: 'anon', path: (data) => data.productId ? 'product-detail.html?id=' + data.productId : 'product-detail.html' },
    { key: 'cart', role: 'user', path: () => 'cart.html' },
    { key: 'checkout', role: 'user', path: (data) => data.cartIds && data.cartIds.length ? 'checkout.html?cartIds=' + data.cartIds.join(',') : 'checkout.html' },
    { key: 'order', role: 'user', path: () => 'order.html' },
    { key: 'coupon-center', role: 'user', path: () => 'coupon-center.html' },
    { key: 'favorites', role: 'user', path: () => 'favorites.html' },
    { key: 'address', role: 'user', path: () => 'address.html' },
    { key: 'profile', role: 'user', path: () => 'profile.html' },
    { key: 'payment', role: 'user', path: (data) => data.paymentNo ? 'payment.html?paymentNo=' + encodeURIComponent(data.paymentNo) : 'payment.html' },
    { key: 'admin-dashboard', role: 'admin', path: () => 'admin-dashboard.html' },
    { key: 'admin-product', role: 'admin', path: () => 'admin-product.html' },
    { key: 'admin-category', role: 'admin', path: () => 'admin-category.html' },
    { key: 'admin-review', role: 'admin', path: () => 'admin-review.html' },
    { key: 'admin-coupon', role: 'admin', path: () => 'admin-coupon.html' },
    { key: 'admin-payment', role: 'admin', path: () => 'admin-payment.html' },
    { key: 'admin-refund', role: 'admin', path: () => 'admin-refund.html' },
    { key: 'admin-after-sale', role: 'admin', path: () => 'admin-after-sale.html' },
    { key: 'admin-order', role: 'admin', path: () => 'order.html' }
];

function parseArgs(argv) {
    const valueOptions = new Set([
        'base-url', 'admin-username', 'admin-password', 'user-username', 'user-password',
        'widths', 'height', 'only', 'pages', 'out-dir', 'json'
    ]);
    const flagOptions = new Set(['screenshots', 'headed', 'verbose', 'quiet', 'help']);
    const options = {};
    for (let i = 0; i < argv.length; i++) {
        const token = argv[i];
        if (!token.startsWith('--')) {
            throw new Error('无法识别的参数：' + token);
        }
        const equalIndex = token.indexOf('=');
        const name = equalIndex > 0 ? token.slice(2, equalIndex) : token.slice(2);
        if (flagOptions.has(name)) {
            options[name] = true;
            continue;
        }
        if (!valueOptions.has(name)) {
            throw new Error('未知参数：--' + name);
        }
        let value;
        if (equalIndex > 0) {
            value = token.slice(equalIndex + 1);
        } else {
            i++;
            if (i >= argv.length) {
                throw new Error('参数 --' + name + ' 缺少取值');
            }
            value = argv[i];
        }
        options[name] = value;
    }
    return options;
}

function printHelp() {
    console.log([
        '青屿商城布局巡检脚本',
        '',
        '用法：node audit-layout.js [选项]',
        '',
        '选项：',
        '  --base-url <url>          站点根地址，默认 ' + DEFAULT_BASE_URL,
        '  --admin-username <name>   管理员用户名，默认 admin',
        '  --admin-password <pwd>    管理员密码，默认读取 AUDIT_ADMIN_PASSWORD',
        '  --user-username <name>    复用已有普通用户；不传则自动注册 audit_<时间戳>',
        '  --user-password <pwd>     配合 --user-username 使用',
        '  --widths <list>           巡检宽度，默认 ' + DEFAULT_WIDTHS,
        '  --height <px>             视口高度，默认 ' + DEFAULT_HEIGHT,
        '  --only <roles>            仅巡检指定角色组：anon,user,admin',
        '  --pages <keys>            仅巡检指定页面 key，逗号分隔',
        '  --screenshots             保存每个检查项的截图；失败项始终保存',
        '  --out-dir <dir>           截图目录，默认 ' + DEFAULT_OUT_DIR,
        '  --json <path>             输出 JSON 报告路径',
        '  --headed                  显示浏览器窗口',
        '  --verbose                 逐项打印通过结果',
        '  --quiet                   仅打印失败与汇总',
        '  --help                    显示本帮助'
    ].join('\n'));
}

function normalizeBaseUrl(value) {
    let url = String(value || DEFAULT_BASE_URL).trim();
    if (!/^https?:\/\//i.test(url)) {
        throw new Error('--base-url 必须以 http:// 或 https:// 开头');
    }
    if (!url.endsWith('/')) {
        url += '/';
    }
    return url;
}

function parseList(value) {
    return String(value || '').split(',').map((item) => item.trim()).filter(Boolean);
}

function parseWidths(value) {
    const widths = parseList(value || DEFAULT_WIDTHS).map((part) => Number(part));
    if (widths.length === 0 || widths.some((width) => !Number.isInteger(width) || width < 280 || width > 4000)) {
        throw new Error('--widths 应为 280-4000 之间的整数列表，例如 320,375,768,1280,1400');
    }
    return widths;
}

function sleep(ms) {
    return new Promise((resolve) => setTimeout(resolve, ms));
}

function loadPuppeteer() {
    const modulePath = process.env.PUPPETEER_CORE_PATH || DEFAULT_PUPPETEER_PATH;
    try {
        return require(modulePath);
    } catch (error) {
        throw new Error('无法加载 puppeteer-core（' + modulePath + '）：' + error.message
            + '；可通过 PUPPETEER_CORE_PATH 指定模块路径');
    }
}

function resolveChromePath() {
    const executablePath = process.env.CHROME_PATH || DEFAULT_CHROME_PATH;
    if (!fs.existsSync(executablePath)) {
        throw new Error('未找到 Chrome 可执行文件（' + executablePath + '）；可通过 CHROME_PATH 指定路径');
    }
    return executablePath;
}

async function createContext(browser) {
    if (typeof browser.createBrowserContext === 'function') {
        return browser.createBrowserContext();
    }
    return browser.createIncognitoBrowserContext();
}

/** 打开空白同源页面，供页面内 fetch 准备巡检数据 */
async function openSetupPage(context, baseUrl) {
    const page = await context.newPage();
    await page.goto(baseUrl + 'login.html', { waitUntil: 'domcontentloaded', timeout: 30000 });
    return page;
}

async function loginAdmin(context, baseUrl, username, password) {
    const page = await openSetupPage(context, baseUrl);
    try {
        return await page.evaluate(async (params) => {
            const apiBase = new URL('api/', location.href).href;
            async function csrfToken() {
                const response = await fetch(new URL('user/csrf-token', apiBase).href, { credentials: 'same-origin' });
                const body = await response.json().catch(() => null);
                if (!response.ok || !body || !body.data || !body.data.token) {
                    throw new Error('获取 CSRF Token 失败：HTTP ' + response.status);
                }
                return body.data.token;
            }
            const token = await csrfToken();
            const loginResponse = await fetch(new URL('user/login', apiBase).href, {
                method: 'POST',
                credentials: 'same-origin',
                headers: {
                    'Content-Type': 'application/json',
                    'X-Requested-With': 'XMLHttpRequest',
                    'X-CSRF-TOKEN': token
                },
                body: JSON.stringify({ username: params.username, password: params.password })
            });
            const loginBody = await loginResponse.json().catch(() => null);
            if (!loginResponse.ok || !loginBody || loginBody.code !== 'OK') {
                const message = loginBody && loginBody.message ? loginBody.message : ('HTTP ' + loginResponse.status);
                throw new Error('管理员登录失败：' + message);
            }
            const infoResponse = await fetch(new URL('user/info', apiBase).href, { credentials: 'same-origin' });
            const infoBody = await infoResponse.json().catch(() => null);
            return infoBody && infoBody.data ? infoBody.data : null;
        }, { username, password });
    } finally {
        await page.close().catch(() => {});
    }
}

/**
 * 准备普通用户巡检数据：必要时注册、登录、加购、创建待支付订单与模拟支付单。
 * 返回 { productId, orderId, cartIds, paymentNo }。
 */
async function prepareUserData(context, baseUrl, options) {
    const page = await openSetupPage(context, baseUrl);
    try {
        return await page.evaluate(async (params) => {
            const apiBase = new URL('api/', location.href).href;

            async function rawFetch(pathname, config) {
                return fetch(new URL(pathname, apiBase).href, Object.assign({ credentials: 'same-origin' }, config || {}));
            }

            async function csrfToken() {
                const response = await rawFetch('user/csrf-token', { headers: { 'X-Requested-With': 'XMLHttpRequest' } });
                const body = await response.json().catch(() => null);
                if (!response.ok || !body || !body.data || !body.data.token) {
                    throw new Error('获取 CSRF Token 失败：HTTP ' + response.status);
                }
                return body.data.token;
            }

            async function api(pathname, method, payload) {
                const headers = { 'X-Requested-With': 'XMLHttpRequest' };
                let bodyText;
                if (payload !== undefined) {
                    headers['Content-Type'] = 'application/json';
                    bodyText = JSON.stringify(payload);
                }
                if (method !== 'GET') {
                    headers['X-CSRF-TOKEN'] = await csrfToken();
                }
                const response = await rawFetch(pathname, { method: method, headers: headers, body: bodyText });
                const text = await response.text();
                let body = null;
                try {
                    body = JSON.parse(text);
                } catch (error) {
                    body = null;
                }
                if (!response.ok || !body || body.code !== 'OK') {
                    const message = body && body.message ? body.message : String(text || '').slice(0, 120);
                    throw new Error(pathname + ' 请求失败（HTTP ' + response.status + '）：' + message);
                }
                return body.data;
            }

            if (params.register) {
                await api('user/register', 'POST', {
                    username: params.username,
                    password: params.password,
                    email: params.username + '@example.local',
                    phone: '13800000000',
                    address: '自动化巡检演示地址'
                });
            }
            await api('user/login', 'POST', { username: params.username, password: params.password });
            await api('user/info', 'GET');

            const productPage = await api('product/page?page=1&size=100', 'GET');
            const products = (productPage && productPage.items) || [];
            let chosen = null;
            for (const product of products.slice(0, 12)) {
                try {
                    const skuData = await api('product/' + product.id + '/skus', 'GET');
                    let skuId = null;
                    if (skuData && skuData.hasSku === true) {
                        const sku = (skuData.skus || []).find((item) => Number(item.status) === 1 && Number(item.stock) > 1);
                        if (!sku) {
                            continue;
                        }
                        skuId = sku.id;
                    } else if (Number(product.stock || 0) <= 1) {
                        continue;
                    }
                    const addPath = 'cart/add?productId=' + encodeURIComponent(product.id)
                        + '&quantity=1' + (skuId ? '&skuId=' + encodeURIComponent(skuId) : '');
                    await api(addPath, 'POST');
                    chosen = { productId: product.id, skuId: skuId, addPath: addPath };
                    break;
                } catch (error) {
                    // 跳过不可加购商品，继续尝试下一个
                }
            }
            if (!chosen) {
                throw new Error('未找到库存大于 1 的可售商品，无法准备购物车与订单巡检数据');
            }

            const cartBeforeOrder = await api('cart/list', 'GET');
            const orderCartIds = (cartBeforeOrder || [])
                .filter((item) => item.available !== false)
                .map((item) => item.id);
            if (orderCartIds.length === 0) {
                throw new Error('加购后购物车为空，无法创建巡检订单');
            }
            const stamp = Date.now();
            const order = await api('order/create', 'POST', {
                cartIds: orderCartIds,
                recipientName: '巡检用户',
                recipientPhone: '13800000000',
                recipientAddress: '自动化巡检演示地址 1 号',
                idempotencyKey: 'audit-order-' + stamp + '-' + Math.random().toString(36).slice(2, 10)
            });

            // 再加购一件，供购物车与结算页渲染数据
            await api(chosen.addPath, 'POST');
            let cartAfterOrder = await api('cart/list', 'GET');
            let cartIds = (cartAfterOrder || [])
                .filter((item) => item.available !== false)
                .map((item) => item.id);
            if (cartIds.length === 0) {
                await api(chosen.addPath, 'POST');
                cartAfterOrder = await api('cart/list', 'GET');
                cartIds = (cartAfterOrder || [])
                    .filter((item) => item.available !== false)
                    .map((item) => item.id);
            }

            let paymentNo = null;
            try {
                const payment = await api('payment/create', 'POST', {
                    orderId: order.orderId,
                    idempotencyKey: 'audit-pay-' + stamp + '-' + Math.random().toString(36).slice(2, 10)
                });
                paymentNo = payment && payment.paymentNo ? payment.paymentNo : null;
            } catch (error) {
                paymentNo = null;
            }

            return {
                productId: chosen.productId,
                orderId: order.orderId,
                orderNo: order.orderNo,
                cartIds: cartIds,
                paymentNo: paymentNo
            };
        }, { username: options.username, password: options.password, register: options.register });
    } finally {
        await page.close().catch(() => {});
    }
}

/** 绑定页面诊断事件，返回重置函数（每次检查前清空错误收集） */
function bindDiagnostics(page) {
    const errors = [];
    page.on('console', (message) => {
        if (message.type() !== 'error') {
            return;
        }
        const text = message.text() || '';
        const locationUrl = (message.location && message.location().url) || '';
        // 匿名访问时 /api/user/info 返回 401 是导航初始化预期行为
        if (/\/api\/user\/info(\?|$)/.test(locationUrl) && /401|Unauthorized/i.test(text)) {
            return;
        }
        errors.push('console: ' + text + (locationUrl ? ' @ ' + locationUrl : ''));
    });
    page.on('pageerror', (error) => {
        errors.push('pageerror: ' + (error && error.message ? error.message : String(error)));
    });
    page.on('response', (response) => {
        const status = response.status();
        if (status < 400) {
            return;
        }
        const url = response.url();
        if (status === 401 && /\/api\/user\/info(\?|$)/.test(url)) {
            return;
        }
        errors.push('http ' + status + ' ' + url);
    });
    return {
        reset: function () {
            errors.length = 0;
        },
        snapshot: function () {
            return Array.from(new Set(errors));
        }
    };
}

/** 等待页面异步渲染稳定 */
async function settlePage(page) {
    await page.waitForNetworkIdle({ idleTime: 400, timeout: 6000 }).catch(() => {});
    await page.waitForFunction(() => {
        const loadings = Array.from(document.querySelectorAll('.loading-state'));
        return loadings.every((element) => {
            const style = getComputedStyle(element);
            return style.display === 'none' || style.visibility === 'hidden' || element.getClientRects().length === 0;
        });
    }, { timeout: 8000 }).catch(() => {});
    await sleep(350);
}

/** 在页面内执行布局检查 */
async function collectLayoutIssues(page) {
    return page.evaluate(() => {
        const doc = document.documentElement;
        const vw = doc.clientWidth || window.innerWidth;
        const issues = { overflow: 0, offenders: [], overlaps: [], unwrappedTables: [] };

        function describe(element) {
            const tag = element.tagName ? element.tagName.toLowerCase() : 'node';
            const id = element.id ? '#' + element.id : '';
            let cls = '';
            if (typeof element.className === 'string' && element.className.trim()) {
                cls = '.' + element.className.trim().split(/\s+/).slice(0, 2).join('.');
            }
            const rawText = (element.textContent || element.value || element.getAttribute('aria-label') || '');
            const text = rawText.trim().replace(/\s+/g, ' ').slice(0, 24);
            return tag + id + cls + (text ? ' "' + text + '"' : '');
        }

        function isClippedByScrollAncestor(element) {
            let parent = element.parentElement;
            while (parent && parent !== document.body && parent !== doc) {
                const style = getComputedStyle(parent);
                if (/(auto|scroll|hidden|clip)/.test(style.overflowX)) {
                    return true;
                }
                parent = parent.parentElement;
            }
            return false;
        }

        // 1. 页面横向溢出
        const scrollWidth = Math.max(doc.scrollWidth, document.body ? document.body.scrollWidth : 0);
        issues.overflow = Math.max(0, scrollWidth - vw);
        if (issues.overflow > 1) {
            const seen = new Set();
            const all = document.querySelectorAll('body *');
            for (let i = 0; i < all.length && issues.offenders.length < 6; i++) {
                const element = all[i];
                const style = getComputedStyle(element);
                if (style.display === 'none' || style.visibility === 'hidden') {
                    continue;
                }
                const rect = element.getBoundingClientRect();
                if (rect.width <= 0 || rect.height <= 0) {
                    continue;
                }
                if (rect.right > vw + 1 && !isClippedByScrollAncestor(element)) {
                    const label = describe(element) + ' (right=' + Math.round(rect.right) + ')';
                    if (!seen.has(label)) {
                        seen.add(label);
                        issues.offenders.push(label);
                    }
                }
            }
        }

        // 2. 可点击控件重叠（忽略父子包含关系）
        const clickableSelector = 'a[href], button, input:not([type="hidden"]), select, textarea, [role="button"], .btn';
        const clickables = [];
        document.querySelectorAll(clickableSelector).forEach((element) => {
            const style = getComputedStyle(element);
            if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) {
                return;
            }
            if (style.pointerEvents === 'none') {
                return;
            }
            const rect = element.getBoundingClientRect();
            if (rect.width < 2 || rect.height < 2) {
                return;
            }
            clickables.push({ el: element, rect: rect, label: describe(element) });
        });
        for (let i = 0; i < clickables.length && issues.overlaps.length < 8; i++) {
            for (let j = i + 1; j < clickables.length && issues.overlaps.length < 8; j++) {
                const a = clickables[i];
                const b = clickables[j];
                if (a.el.contains(b.el) || b.el.contains(a.el)) {
                    continue;
                }
                const overlapX = Math.min(a.rect.right, b.rect.right) - Math.max(a.rect.left, b.rect.left);
                const overlapY = Math.min(a.rect.bottom, b.rect.bottom) - Math.max(a.rect.top, b.rect.top);
                if (overlapX > 4 && overlapY > 4) {
                    issues.overlaps.push(a.label + ' <-> ' + b.label + ' (' + Math.round(overlapX) + 'x' + Math.round(overlapY) + ')');
                }
            }
        }

        // 3. 未包裹在滚动容器内且溢出的表格
        document.querySelectorAll('table').forEach((table) => {
            const style = getComputedStyle(table);
            if (style.display === 'none' || style.visibility === 'hidden') {
                return;
            }
            // 小屏下已转换为卡片布局的表格不按表格检查
            if (style.display !== 'table' && style.display !== 'inline-table') {
                return;
            }
            if (table.closest('.table-responsive, .table-scroll, .table-wrap')) {
                return;
            }
            const rect = table.getBoundingClientRect();
            if (rect.width <= 0 || rect.height <= 0) {
                return;
            }
            const parent = table.parentElement;
            const parentRect = parent ? parent.getBoundingClientRect() : null;
            const parentOverflow = parent ? getComputedStyle(parent).overflowX : 'visible';
            if (rect.right > vw + 1 || (parentRect && rect.width > parentRect.width + 1 && parentOverflow === 'visible')) {
                issues.unwrappedTables.push(describe(table) + ' (width=' + Math.round(rect.width) + ', viewport=' + vw + ')');
            }
        });

        return issues;
    });
}

async function main() {
    let args;
    try {
        args = parseArgs(process.argv.slice(2));
    } catch (error) {
        console.error('参数错误：' + error.message);
        process.exitCode = 2;
        return;
    }
    if (args.help) {
        printHelp();
        return;
    }

    let baseUrl;
    let widths;
    let height;
    let selectedRoles;
    let selectedPages;
    try {
        baseUrl = normalizeBaseUrl(args['base-url']);
        widths = parseWidths(args.widths);
        height = Number(args.height || DEFAULT_HEIGHT);
        if (!Number.isInteger(height) || height < 400) {
            throw new Error('--height 应为不小于 400 的整数');
        }
        selectedRoles = new Set(parseList(args.only || 'anon,user,admin'));
        const validRoles = ['anon', 'user', 'admin'];
        selectedRoles.forEach((role) => {
            if (validRoles.indexOf(role) < 0) {
                throw new Error('--only 只支持 anon,user,admin：' + role);
            }
        });
        const pageKeys = parseList(args.pages || '');
        if (pageKeys.length > 0) {
            const known = PAGES.map((page) => page.key);
            const unknown = pageKeys.filter((key) => known.indexOf(key) < 0);
            if (unknown.length > 0) {
                throw new Error('未知页面 key：' + unknown.join(',') + '；可选：' + known.join(','));
            }
        }
        selectedPages = PAGES.filter((page) => selectedRoles.has(page.role)
            && (pageKeys.length === 0 || pageKeys.indexOf(page.key) >= 0));
        if (selectedPages.length === 0) {
            throw new Error('没有匹配的巡检页面，请检查 --only 与 --pages');
        }
    } catch (error) {
        console.error('参数错误：' + error.message);
        process.exitCode = 2;
        return;
    }

    const adminUsername = args['admin-username'] || 'admin';
    const adminPassword = args['admin-password'] || process.env.AUDIT_ADMIN_PASSWORD || '';
    const needsAdmin = selectedPages.some((page) => page.role === 'admin');
    if (needsAdmin && !adminPassword) {
        console.error('缺少管理员密码：请传入 --admin-password 或设置环境变量 AUDIT_ADMIN_PASSWORD');
        process.exitCode = 2;
        return;
    }
    if (args['user-username'] && !args['user-password']) {
        console.error('复用已有普通用户时必须同时传入 --user-password');
        process.exitCode = 2;
        return;
    }

    let puppeteer;
    let executablePath;
    try {
        puppeteer = loadPuppeteer();
        executablePath = resolveChromePath();
    } catch (error) {
        console.error(error.message);
        process.exitCode = 2;
        return;
    }

    const outDir = args['out-dir'] || DEFAULT_OUT_DIR;
    const saveAllScreenshots = args.screenshots === true;
    const quiet = args.quiet === true && args.verbose !== true;
    const verbose = args.verbose === true;
    const startedAt = new Date();
    const checks = [];

    console.log('开始巡检：' + baseUrl + '（宽度 ' + widths.join('/') + '，页面 ' + selectedPages.length + ' 个）');

    let browser;
    try {
        browser = await puppeteer.launch({
            executablePath: executablePath,
            headless: !args.headed,
            args: ['--no-sandbox', '--disable-gpu', '--force-device-scale-factor=1', '--hide-scrollbars']
        });

        const anonContext = await createContext(browser);
        const userContext = selectedPages.some((page) => page.role === 'user') ? await createContext(browser) : null;
        const adminContext = needsAdmin ? await createContext(browser) : null;

        const prepared = { productId: null, cartIds: [], paymentNo: null };
        if (userContext) {
            const reuseUser = Boolean(args['user-username']);
            const username = reuseUser ? args['user-username'] : ('audit_' + Date.now());
            const password = reuseUser ? args['user-password'] : AUTO_USER_PASSWORD;
            console.log('准备普通用户数据：' + username + (reuseUser ? '（复用已有用户）' : '（自动注册）'));
            const data = await prepareUserData(userContext, baseUrl, {
                username: username,
                password: password,
                register: !reuseUser
            });
            Object.assign(prepared, data);
            console.log('  productId=' + prepared.productId + ' orderId=' + prepared.orderId
                + ' cartIds=' + (prepared.cartIds || []).join(',') + ' paymentNo=' + (prepared.paymentNo || '无'));
        }
        if (adminContext) {
            const adminInfo = await loginAdmin(adminContext, baseUrl, adminUsername, adminPassword);
            if (!adminInfo || Number(adminInfo.role) !== 1) {
                throw new Error('管理员账号 ' + adminUsername + ' 登录后角色不是管理员，请检查 APP_DEMO_ADMIN_ENABLED 与密码');
            }
            console.log('管理员已登录：' + adminUsername);
        }

        const pages = {};
        for (const role of ['anon', 'user', 'admin']) {
            if (!selectedPages.some((page) => page.role === role)) {
                continue;
            }
            const context = role === 'anon' ? anonContext : (role === 'user' ? userContext : adminContext);
            const page = await context.newPage();
            pages[role] = { page: page, diagnostics: bindDiagnostics(page) };
        }

        if (saveAllScreenshots) {
            fs.mkdirSync(outDir, { recursive: true });
        }

        for (const def of selectedPages) {
            const entry = pages[def.role];
            const page = entry.page;
            const relPath = def.path(prepared);
            const url = baseUrl + relPath;
            const expectedPath = '/' + relPath.split('?')[0];
            const pageChecks = [];

            for (const width of widths) {
                await page.setViewport({ width: width, height: height, deviceScaleFactor: 1 });
                entry.diagnostics.reset();
                const failures = [];
                let navError = null;
                try {
                    await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
                } catch (error) {
                    navError = '页面导航失败：' + error.message;
                }
                let issues = { overflow: 0, offenders: [], overlaps: [], unwrappedTables: [] };
                if (navError) {
                    failures.push(navError);
                } else {
                    await settlePage(page);
                    let finalUrl;
                    try {
                        finalUrl = new URL(page.url());
                    } catch (error) {
                        finalUrl = null;
                    }
                    if (!finalUrl || !finalUrl.pathname.endsWith(expectedPath)) {
                        failures.push('页面发生意外跳转：' + page.url());
                    }
                    try {
                        issues = await collectLayoutIssues(page);
                    } catch (error) {
                        failures.push('布局检查执行失败：' + error.message);
                    }
                    if (issues.overflow > 1) {
                        failures.push('页面横向溢出 +' + issues.overflow + 'px'
                            + (issues.offenders.length ? ' | ' + issues.offenders.join(' ; ') : ''));
                    }
                    issues.overlaps.forEach((item) => failures.push('可点击控件重叠：' + item));
                    issues.unwrappedTables.forEach((item) => failures.push('未包裹表格溢出：' + item));
                    entry.diagnostics.snapshot().forEach((item) => failures.push('运行错误：' + item));
                }

                const check = {
                    page: def.key,
                    role: def.role,
                    width: width,
                    url: url,
                    ok: failures.length === 0,
                    failures: failures,
                    issues: issues
                };
                if (!check.ok || saveAllScreenshots) {
                    fs.mkdirSync(outDir, { recursive: true });
                    const screenshotPath = path.join(outDir, def.key + '-' + width + '.png');
                    try {
                        await page.screenshot({ path: screenshotPath, fullPage: false });
                        check.screenshot = screenshotPath;
                    } catch (error) {
                        // 截图失败不影响巡检结论
                    }
                }
                checks.push(check);
                pageChecks.push(check);
            }

            const failedInPage = pageChecks.filter((check) => !check.ok);
            if (failedInPage.length === 0) {
                if (!quiet) {
                    console.log('[通过] ' + def.key + '（' + def.role + '）：' + widths.join('/') + ' 共 ' + widths.length + ' 项');
                }
            } else {
                console.log('[失败] ' + def.key + '（' + def.role + '）：' + failedInPage.length + '/' + widths.length + ' 项');
                failedInPage.forEach((check) => {
                    console.log('  @' + check.width + ' ' + check.url);
                    check.failures.forEach((failure) => console.log('    - ' + failure));
                    if (check.screenshot) {
                        console.log('    截图：' + check.screenshot);
                    }
                });
            }
            if (verbose) {
                pageChecks.filter((check) => check.ok).forEach((check) => {
                    console.log('  [OK] ' + def.key + ' @' + check.width);
                });
            }
        }
    } catch (error) {
        console.error('巡检执行失败：' + (error && error.message ? error.message : String(error)));
        process.exitCode = 2;
        return;
    } finally {
        if (browser) {
            await browser.close().catch(() => {});
        }
    }

    const finishedAt = new Date();
    const failedChecks = checks.filter((check) => !check.ok);
    const summary = {
        startedAt: startedAt.toISOString(),
        finishedAt: finishedAt.toISOString(),
        durationMs: finishedAt.getTime() - startedAt.getTime(),
        baseUrl: baseUrl,
        widths: widths,
        pages: Array.from(new Set(checks.map((check) => check.page))),
        totalChecks: checks.length,
        failedChecks: failedChecks.length
    };
    if (args.json) {
        try {
            fs.mkdirSync(path.dirname(path.resolve(args.json)), { recursive: true });
            fs.writeFileSync(args.json, JSON.stringify({ summary: summary, checks: checks }, null, 2), 'utf8');
            console.log('JSON 报告：' + args.json);
        } catch (error) {
            console.error('写入 JSON 报告失败：' + error.message);
        }
    }
    console.log('巡检完成：' + summary.pages.length + ' 个页面 × ' + widths.length + ' 个宽度 = '
        + summary.totalChecks + ' 项，失败 ' + summary.failedChecks + ' 项');
    process.exitCode = summary.failedChecks > 0 ? 1 : 0;
}

main().catch((error) => {
    console.error('巡检执行异常：' + (error && error.stack ? error.stack : String(error)));
    process.exitCode = 2;
});
