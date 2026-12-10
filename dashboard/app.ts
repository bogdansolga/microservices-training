// The dashboard page: polls /api/status and renders the components, their logs and the latest orders.
// Served by server.ts with its types stripped, so it may only use erasable TypeScript syntax.

interface ComponentStatus {
    name: string;
    port: number;
    url?: string;
    state: 'up' | 'down' | 'failed';
    log: string[];
}

interface Order {
    orderId: number;
    customerId: number;
    total: number;
    status: string;
    creationDate: string;
}

interface Status {
    time: string;
    components: ComponentStatus[];
    orders: Order[];
}

const REFRESH_MS = 2000;

const componentsElement = document.querySelector<HTMLElement>('#components')!;
const ordersElement = document.querySelector<HTMLElement>('#orders')!;
const updatedElement = document.querySelector<HTMLElement>('#updated')!;
const orderButton = document.querySelector<HTMLButtonElement>('#place-order')!;
const orderResult = document.querySelector<HTMLElement>('#order-result')!;

function escapeHtml(text: string): string {
    return text.replace(/[&<>"]/g, (char) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[char]!);
}

// one collapsible panel per component, created once and then updated in place,
// so that the open panels and their scroll positions are kept across refreshes
function panelFor(component: ComponentStatus): HTMLDetailsElement {
    let panel = componentsElement.querySelector<HTMLDetailsElement>(`details[data-name="${component.name}"]`);
    if (!panel) {
        panel = document.createElement('details');
        panel.dataset.name = component.name;
        panel.className = 'card';
        const title = component.url
            ? `<a href="${component.url}" target="_blank">${component.name}</a>`
            : component.name;
        panel.innerHTML = `
            <summary>
                <span class="name">${title}</span>
                <span class="port">:${component.port}</span>
                <span class="last-line"></span>
                <span class="state"></span>
            </summary>
            <pre></pre>`;
        componentsElement.append(panel);
    }
    return panel;
}

function renderComponent(component: ComponentStatus): void {
    const panel = panelFor(component);
    panel.classList.remove('up', 'down', 'failed');
    panel.classList.add(component.state);
    panel.querySelector('.state')!.textContent = component.state.toUpperCase();
    panel.querySelector('.last-line')!.textContent = component.log.at(-1) ?? '';

    const pre = panel.querySelector('pre')!;
    const text = component.log.length > 0 ? component.log.join('\n') : '(no log yet)';
    if (pre.textContent !== text) {
        // keep following the end of the log, unless it was scrolled up to read older lines
        const atEnd = pre.scrollHeight - pre.scrollTop - pre.clientHeight < 24;
        pre.textContent = text;
        if (atEnd) {
            pre.scrollTop = pre.scrollHeight;
        }
    }
}

function renderOrders(orders: Order[]): string {
    if (orders.length === 0) {
        return '<p class="muted">No orders yet: place one.</p>';
    }
    const rows = orders
        .map((order) => `
            <tr>
                <td>${order.orderId}</td>
                <td>${order.customerId}</td>
                <td>${order.total.toFixed(2)}</td>
                <td class="status ${escapeHtml(order.status)}">${escapeHtml(order.status)}</td>
                <td>${new Date(order.creationDate).toLocaleTimeString()}</td>
            </tr>`)
        .join('');
    return `<table>
        <thead><tr><th>Order</th><th>Customer</th><th>Total</th><th>Status</th><th>Created</th></tr></thead>
        <tbody>${rows}</tbody>
    </table>`;
}

async function refresh(): Promise<void> {
    try {
        const response = await fetch('/api/status');
        const status: Status = await response.json();
        status.components.forEach(renderComponent);
        ordersElement.innerHTML = renderOrders(status.orders);
        updatedElement.textContent = `Updated ${new Date(status.time).toLocaleTimeString()}`;
    } catch {
        updatedElement.textContent = 'The dashboard server is not reachable';
    }
}

// opening a panel shows the end of its log
componentsElement.addEventListener('toggle', (event) => {
    const panel = event.target as HTMLDetailsElement;
    if (panel.open) {
        const pre = panel.querySelector('pre')!;
        pre.scrollTop = pre.scrollHeight;
    }
}, true);

orderButton.addEventListener('click', async () => {
    orderButton.disabled = true;
    try {
        const response = await fetch('/api/order', { method: 'POST' });
        const result: { status: number; body: string } = await response.json();
        orderResult.textContent = `HTTP ${result.status}: ${result.body}`;
    } finally {
        orderButton.disabled = false;
        await refresh();
    }
});

refresh();
setInterval(refresh, REFRESH_MS);
