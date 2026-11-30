// HTTP Sender de ZAP. El iniciador lo suministra ZAP; no se deduce de la URL.
var System = Java.type('java.lang.System');
var UUID = Java.type('java.util.UUID');
var HttpSender = Java.type('org.parosproxy.paros.network.HttpSender');
var URI = Java.type('java.net.URI');

function sendingRequest(message, initiator, helper) {
    var header = message.getRequestHeader();
    var target = new URI(System.getenv('AXIZ_DAST_TARGET'));
    var actual = new URI(String(header.getURI()));
    if (!target.getScheme().equals(actual.getScheme()) ||
        !target.getAuthority().equals(actual.getAuthority())) {
        header.setHeader('Authorization', null);
        return;
    }
    var machine = System.getenv('AXIZ_DAST_MACHINE_TOKEN');
    var token = System.getenv('AXIZ_DAST_TOKEN');
    if (machine && /\/payment-orders\/[^/]+\/status$/.test(String(actual.getPath()))) token = machine;
    header.setHeader('Authorization', 'Bearer ' + token);
    header.setHeader('X-Axiz-Scan-Run', System.getenv('AXIZ_DAST_RUN'));
    header.setHeader('X-Axiz-Scan-Origin', initiator === HttpSender.ACTIVE_SCANNER_INITIATOR ? 'active' : 'preparation');
    if (/^(POST|PUT|PATCH|DELETE)$/.test(String(header.getMethod()))) {
        header.setHeader('Idempotency-Key', String(UUID.randomUUID()));
    }
}

function responseReceived(message, initiator, helper) {}
