// A loopback way into an Atmosphere in a Box network, which publishes no ports.
// Tunnels HTTPS to the sandbox gateway for sandbox names only. No TLS is
// terminated here, so clients still check certificates against the sandbox CA.
import { createServer } from 'node:http';
import { connect } from 'node:net';

const domain = process.env.SANDBOX_DOMAIN || 'atmosbox.test';
const gateway = process.env.SANDBOX_GATEWAY || 'gateway';

const server = createServer((request, response) => response.writeHead(403).end());

server.on('connect', (request, client, head) => {
	const [host, port] = request.url.toLowerCase().split(':');
	client.on('error', () => client.destroy());
	if (port !== '443' || !host.endsWith(`.${domain}`)) {
		client.end('HTTP/1.1 403 Forbidden\r\n\r\n');
		return;
	}
	const upstream = connect(443, gateway, () => {
		client.write('HTTP/1.1 200 Connection Established\r\n\r\n');
		upstream.write(head);
		client.pipe(upstream).pipe(client);
	});
	upstream.on('error', () => client.destroy());
	client.on('close', () => upstream.destroy());
});

server.listen(8888);
