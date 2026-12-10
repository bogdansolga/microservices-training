// A minimal dashboard for the reference services: no dependencies, no build step.
// Run with Node 22.18+ (which runs TypeScript directly): node dashboard/server.ts
// It serves the page, the client code (app.ts, with its types stripped) and a small JSON API.

import { createServer, type IncomingMessage, type ServerResponse } from 'node:http';
import { connect } from 'node:net';
import { open, readFile } from 'node:fs/promises';
import { stripTypeScriptTypes } from 'node:module';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const HERE = dirname(fileURLToPath(import.meta.url));
const LOG_DIR = process.env.RUN_LOG_DIR ?? join(HERE, '..', '.run', 'logs');
const PORT = Number(process.env.DASHBOARD_PORT ?? 8090);
const LOG_LINES = 300;
const ORDERS_URL = 'http://localhost:8081/order';

interface Component {
    name: string;
    port: number;
    url?: string;
}

const COMPONENTS: Component[] = [
    { name: 'kafka', port: 9092 },
    // the services have no page at '/': only the order list is linked
    { name: 'order-service', port: 8081, url: 'http://localhost:8081/order' },
    { name: 'billing-service', port: 8082 },
    { name: 'customer-service', port: 8083 },
    { name: 'restaurant-service', port: 8084 },
    { name: 'delivery-service', port: 8085 },
];

const SAMPLE_ORDER = {
    orderId: 10,
    customerId: 20,
    orderItems: [{ orderItemId: 10, productName: 'Cookies for Maria', productPrice: 5 }],
};

function isPortOpen(port: number): Promise<boolean> {
    return new Promise((resolve) => {
        const socket = connect({ host: '127.0.0.1', port });
        socket.setTimeout(500);
        socket.once('connect', () => { socket.destroy(); resolve(true); });
        socket.once('timeout', () => { socket.destroy(); resolve(false); });
        socket.once('error', () => resolve(false));
    });
}

// the end of a log file, without colors and stack trace lines
async function readLogTail(name: string, bytes = 256 * 1024): Promise<string[]> {
    try {
        const file = await open(join(LOG_DIR, `${name}.log`));
        try {
            const { size } = await file.stat();
            const start = Math.max(0, size - bytes);
            const buffer = Buffer.alloc(size - start);
            await file.read(buffer, 0, buffer.length, start);
            return buffer.toString('utf8')
                .replace(/\x1b\[[0-9;]*m/g, '')
                .split('\n')
                .filter((line) => line.trim() !== '' && !/^\s+at /.test(line) && !/^\s*\.\.\. \d+ more/.test(line));
        } finally {
            await file.close();
        }
    } catch {
        return [];
    }
}

interface Order {
    orderId: number;
    customerId: number;
    total: number;
    status: string;
    creationDate: string;
}

// the newest orders, from the order-service REST API (empty while it is down)
async function readOrders(): Promise<Order[]> {
    try {
        const response = await fetch(`${ORDERS_URL}?limit=15`, { signal: AbortSignal.timeout(1500) });
        return response.ok ? await response.json() as Order[] : [];
    } catch {
        return [];
    }
}

async function status() {
    const components = await Promise.all(COMPONENTS.map(async (component) => {
        const up = await isPortOpen(component.port);
        const lines = await readLogTail(component.name);
        const failed = !up && lines.some((line) => line.includes('APPLICATION FAILED TO START'));
        return {
            ...component,
            state: up ? 'up' : failed ? 'failed' : 'down',
            log: lines.slice(-LOG_LINES),
        };
    }));
    return { time: new Date().toISOString(), components, orders: await readOrders() };
}

async function placeOrder() {
    const response = await fetch(ORDERS_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(SAMPLE_ORDER),
    });
    return { status: response.status, body: await response.text() };
}

function send(response: ServerResponse, code: number, type: string, body: string) {
    response.writeHead(code, { 'Content-Type': type, 'Cache-Control': 'no-store' });
    response.end(body);
}

async function handle(request: IncomingMessage, response: ServerResponse) {
    const path = new URL(request.url ?? '/', 'http://localhost').pathname;

    if (request.method === 'GET' && path === '/') {
        send(response, 200, 'text/html; charset=utf-8', await readFile(join(HERE, 'index.html'), 'utf8'));
    } else if (request.method === 'GET' && path === '/app.ts') {
        // browsers run modules by their content type, not by their extension: the types are stripped on the fly
        const source = await readFile(join(HERE, 'app.ts'), 'utf8');
        send(response, 200, 'text/javascript; charset=utf-8', stripTypeScriptTypes(source));
    } else if (request.method === 'GET' && path === '/api/status') {
        send(response, 200, 'application/json', JSON.stringify(await status()));
    } else if (request.method === 'POST' && path === '/api/order') {
        try {
            send(response, 200, 'application/json', JSON.stringify(await placeOrder()));
        } catch (error) {
            send(response, 502, 'application/json', JSON.stringify({ status: 0, body: String(error) }));
        }
    } else {
        send(response, 404, 'text/plain', 'Not found');
    }
}

createServer((request, response) => {
    handle(request, response).catch((error) => send(response, 500, 'text/plain', String(error)));
}).listen(PORT, () => console.log(`Dashboard on http://localhost:${PORT} (logs from ${LOG_DIR})`));
