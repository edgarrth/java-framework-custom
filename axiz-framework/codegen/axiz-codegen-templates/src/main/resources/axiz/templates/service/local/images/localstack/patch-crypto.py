"""Compatibilidad de LocalStack 4.14 con PyOpenSSL 26 sin descargar claves TLS."""

from pathlib import Path


target = Path("/opt/code/localstack/localstack-core/localstack/utils/crypto.py")
source = target.read_text()
start = "    # create a key pair\n"
end = '    file_content = f"{key_file_content}\\n{cert_file_content}"\n'
if source.count(start) != 1 or source.count(end) != 1:
    raise RuntimeError("Cambió la función upstream de certificados; revisar el parche")
begin, finish = source.index(start), source.index(end)
if begin >= finish or "cert.add_extensions(" not in source[begin:finish]:
    raise RuntimeError("La implementación upstream no coincide con LocalStack 4.14")
replacement = '''    # Certificado efímero local: PyOpenSSL 26 eliminó X509.add_extensions.
    from datetime import datetime, timedelta, timezone
    from ipaddress import ip_address
    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import rsa
    from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID

    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    subject = x509.Name([
        x509.NameAttribute(NameOID.ORGANIZATION_NAME, "LocalStack Org"),
        x509.NameAttribute(NameOID.COMMON_NAME, "localhost"),
    ])
    names = [x509.DNSName(name) for name in sorted({
        "localhost", "test.localhost.atlassian.io", "localhost.localstack.cloud",
        localstack_host().host,
    })]
    names.extend([x509.IPAddress(ip_address("127.0.0.1")), x509.IPAddress(ip_address("::1"))])
    now = datetime.now(timezone.utc)
    cert = (
        x509.CertificateBuilder()
        .subject_name(subject).issuer_name(subject).public_key(key.public_key())
        .serial_number(serial_number or x509.random_serial_number())
        .not_valid_before(now - timedelta(minutes=1))
        .not_valid_after(now + timedelta(days=365))
        .add_extension(x509.SubjectAlternativeName(names), critical=False)
        .add_extension(x509.BasicConstraints(ca=False, path_length=None), critical=True)
        .add_extension(x509.KeyUsage(
            digital_signature=True, content_commitment=True, key_encipherment=True,
            data_encipherment=False, key_agreement=False, key_cert_sign=False,
            crl_sign=False, encipher_only=False, decipher_only=False,
        ), critical=True)
        .add_extension(x509.ExtendedKeyUsage([ExtendedKeyUsageOID.SERVER_AUTH]), critical=True)
        .sign(key, hashes.SHA256())
    )
    cert_file_content = cert.public_bytes(serialization.Encoding.PEM).decode("ascii").strip()
    key_file_content = key.private_bytes(
        serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
        serialization.NoEncryption(),
    ).decode("ascii").strip()
'''
target.write_text(source[:begin] + replacement + source[finish:])

# Twisted configura ALPN después de crear Connection; PyOpenSSL 26 ya no permite
# mutar un Context utilizado. LocalStack comparte un contexto por listener:
# negociar sus protocolos una sola vez, antes de aceptar la primera conexión.
target = Path("/opt/code/localstack/localstack-core/localstack/aws/serving/twisted.py")
source = target.read_text()
old = "class TLSMultiplexerFactory(TLSMemoryBIOFactory):\n    protocol = TLSMultiplexer\n"
new = '''class TLSMultiplexerFactory(TLSMemoryBIOFactory):
    protocol = TLSMultiplexer

    def __init__(self, contextFactory, isClient, wrappedFactory, clock=None):
        from twisted.internet._sslverify import _setAcceptableProtocols

        if interfaces.IProtocolNegotiationFactory.providedBy(wrappedFactory):
            _setAcceptableProtocols(contextFactory.getContext(), wrappedFactory.acceptableProtocols())
        super().__init__(contextFactory, isClient, wrappedFactory, clock=clock)

    def _applyProtocolNegotiation(self, connection):
        # ALPN ya quedó fijado antes de crear conexiones sobre el contexto compartido.
        return
'''
if source.count(old) != 1:
    raise RuntimeError("Cambió el adaptador TLS upstream; revisar la configuración previa de ALPN")
target.write_text(source.replace(old, new))
