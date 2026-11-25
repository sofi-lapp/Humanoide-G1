import os

# Los tests no anuncian el backend en la red real (mDNS); el test de anuncio lo hace a propósito.
os.environ.setdefault("HABITAT_ANNOUNCE", "0")
os.environ.pop("HABITAT_PAIRING_CODE", None)  # sin código salvo en el test que lo pide


def operator(client, name: str = "Operador de prueba") -> dict[str, str]:
    """Abre la sesión del operador y devuelve el header que exigen las órdenes."""
    r = client.post("/api/session", json={"operator": name})
    assert r.status_code == 200, r.text
    return {"X-Habitat-Session": r.json()["token"]}
