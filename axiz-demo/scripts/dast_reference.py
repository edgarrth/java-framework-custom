"""Referencias funcionales e identificadores reales de la demo local desechable.

Estas solicitudes quedan fuera de la cobertura activa de ZAP. Deben aprobarse
antes de considerar significativo un escaneo de ataques.
"""
import copy
import json
import time
import uuid
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen

CUSTOMER = "C-1001"
ORDER = {"customerId": CUSTOMER, "debtorAccount": "1910012345678",
         "creditorCci": "00219100123456789053", "amount": 1.25, "currency": "PEN"}
BENEFICIARY = {"alias": "DAST local fixture", "holderName": "Ana Demo",
               "cci": ORDER["creditorCci"], "currency": "PEN"}


def cci_fixture():
    # Mismos dígitos de control alternos que el perfil cci-strict de la demo.
    base = "002191" + str(uuid.uuid4().int % (10 ** 12)).zfill(12)
    def digit(part):
        products = [int(value) * (1 if index % 2 == 0 else 2) for index, value in enumerate(part)]
        return str((-sum(value // 10 + value % 10 for value in products)) % 10)
    return base + digit(base[:6]) + digit(base[6:])


def beneficiary():
    return {**BENEFICIARY, "cci": cci_fixture()}


def request(target, method, path, token, body=None):
    data = None if body is None else json.dumps(body).encode()
    req = Request(target.rstrip("/") + path, data=data, method=method,
                  headers={"Authorization": "Bearer " + token,
                           "Content-Type": "application/json",
                           "Idempotency-Key": str(uuid.uuid4())})
    try:
        with urlopen(req, timeout=25) as response:
            raw = response.read()
            return response.status, json.loads(raw) if raw else {}
    except HTTPError as error:
        # Nunca incluir cuerpos ni tokens en la salida de diagnóstico.
        raise ValueError(f"Reference failed: {method} {path.split('?')[0]} HTTP {error.code}") from None


def prepare(service, targets, token, machine_token, contract, run_id):
    target = targets[service]
    order_input = {**ORDER, "creditorCci": cci_fixture()}
    references, examples, values = {}, {}, {"customerId": CUSTOMER}

    def call(method, template, body=None, *, path=None, machine=service in {"banking-core", "payment-network-gateway"}, record=True):
        concrete = path or template
        for name, value in values.items():
            concrete = concrete.replace("{" + name + "}", str(value))
        status, result = request(target, method, concrete, machine_token if machine else token, body)
        if record:
            # La clave sigue la plantilla OpenAPI, nunca el identificador concreto del fixture.
            references[method + " " + urlsplit(target).path.rstrip("/") + template] = status
        if body is not None:
            examples[(method.lower(), template)] = body
        return result

    if service == "beneficiaries":
        path = "/v1/customers/{customerId}/beneficiaries"
        created = call("POST", path, beneficiary())
        values["beneficiaryId"] = created["id"]
        call("GET", path)
        item = path + "/{beneficiaryId}"
        call("GET", item)
        call("PUT", item, {"alias": "DAST updated"})
        disposable = call("POST", path, beneficiary(), record=False)
        call("DELETE", item, path=path.replace("{customerId}", CUSTOMER) + "/" + disposable["id"])
        # Un registro nuevo para ataques DELETE conserva los fixtures de lectura y actualización.
        deletion = call("POST", path, beneficiary(), record=False)
        values["delete:beneficiaryId"] = deletion["id"]
    elif service == "payment-orders":
        path = "/v1/payment-orders"
        created = call("POST", path, order_input)
        values["orderId"] = created["id"]
        call("GET", path, path=path + "?" + urlencode({"customerId": CUSTOMER}))
        call("GET", path + "/{orderId}")
        call("POST", path + "/{orderId}/status", {"status": "PROCESSING"}, machine=True)
    elif service == "payment-network-gateway":
        call("POST", "/v1/transfers", {"creditorCci": order_input["creditorCci"],
             "amount": 1.25, "currency": "PEN", "reference": "DAST-" + uuid.uuid4().hex[:20]})
    elif service == "banking-core":
        for operation in ("debits", "credits"):
            template = "/v1/" + operation
            body = copy.deepcopy(contract["paths"][template]["post"]["requestBody"]["content"]["application/json"]["example"])
            body["amount"] = 1.25
            body["holderId"] = CUSTOMER
            body["reference"] = "DAST-" + uuid.uuid4().hex[:20]
            result = call("POST", template, body)
            if operation == "debits":
                values["movementId"] = result["movementId"]
        call("POST", "/v1/debits/{movementId}/reversal")
    elif service == "payment-process":
        # Un usuario crea la orden; el token de máquina ejecuta el proceso.
        _, order = request(targets["payment-orders"], "POST", "/v1/payment-orders", token, order_input)
        body = {"paymentOrderId": order["id"], "operationNumber": order["operationNumber"], "customerId": CUSTOMER,
                **{k: order_input[k] for k in ("debtorAccount", "creditorCci", "amount", "currency")}}
        result = call("POST", "/v1/payment-processes", body, machine=True)
        values["processId"] = result["processId"]
        call("GET", "/v1/payment-processes/{processId}", machine=True)
    elif service in {"payments-ux", "payments-history"}:
        beneficiary_path = f"/v1/customers/{CUSTOMER}/beneficiaries"
        _, created_beneficiary = request(targets["beneficiaries"], "POST", beneficiary_path, token, beneficiary())
        body = {"beneficiaryId": created_beneficiary["id"], "debtorAccount": order_input["debtorAccount"],
                "amount": 1.25, "currency": "PEN", "description": "DAST reference"}
        payment_status, payment = request(targets["payments-ux"], "POST", "/v1/payments", token, body)
        values["paymentId"] = payment["paymentId"]
        if service == "payments-ux":
            references["POST " + urlsplit(target).path.rstrip("/") + "/v1/payments"] = payment_status
            examples[("post", "/v1/payments")] = body
            call("GET", "/v1/payments/{paymentId}")
            call("GET", "/v1/beneficiaries")
        else:
            for attempt in range(30):
                try:
                    call("GET", "/v1/payments/{paymentId}")
                    break
                except ValueError:
                    if attempt == 29:
                        raise
                    time.sleep(1)
            call("GET", "/v1/customers/{customerId}/payments")
    else:
        raise ValueError("Unsupported demo service")

    # ZAP importa este contrato derivado conservando cada operación y requisito de seguridad.
    # Solo los valores del fixture y la URL del servidor se adaptan a esta ejecución.
    derived = copy.deepcopy(contract)
    derived["servers"] = [{"url": target}]
    for path, item in derived["paths"].items():
        for method, operation in item.items():
            if method not in {"get", "post", "patch", "put", "delete", "head", "options", "trace"}:
                continue
            if (method, path) in examples:
                operation["requestBody"]["content"]["application/json"]["example"] = examples[(method, path)]
            parameters = copy.deepcopy(item.get("parameters", [])) + copy.deepcopy(operation.get("parameters", []))
            for parameter in parameters:
                if "$ref" in parameter:
                    ref = parameter["$ref"].split("/")[-1]
                    parameter.update(copy.deepcopy(derived["components"]["parameters"][ref]))
                    parameter.pop("$ref", None)
                name = parameter.get("name")
                if name in values:
                    parameter["example"] = values.get(method + ":" + name, values[name])
            operation["parameters"] = parameters
        item.pop("parameters", None)
    return {"run": run_id, "operations": references}, derived
