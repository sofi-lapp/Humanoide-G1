"""Anuncio del backend en la red local (mDNS / DNS-SD), para que la app lo encuentre sin escribir direcciones.

Es el mismo mecanismo que usan impresoras o Chromecast: el servicio `_habitat._tcp` se publica con la IP de esta
computadora y el puerto; la app lo busca con NsdManager. El emulador de Android no recibe multicast (está detrás de
una NAT), así que allí la app cae en la dirección manual; en un teléfono en el mismo Wi-Fi lo encuentra solo.
"""
from __future__ import annotations

import logging
import socket
from typing import Optional

from zeroconf import IPVersion, ServiceInfo, Zeroconf

log = logging.getLogger(__name__)

SERVICE_TYPE = "_habitat._tcp.local."


def local_addresses() -> list[str]:
    """IPv4 de esta computadora en la red local (la de la interfaz con salida, no 127.0.0.1)."""
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("10.255.255.255", 1))  # no envía nada: solo elige la interfaz con ruta
            return [s.getsockname()[0]]
    except OSError:
        return []


def service_info(port: int, robot_name: str, addresses: list[str]) -> ServiceInfo:
    return ServiceInfo(
        SERVICE_TYPE,
        f"Habitat · {socket.gethostname().split('.')[0]}.{SERVICE_TYPE}",
        addresses=[socket.inet_aton(a) for a in addresses],
        port=port,
        properties={"robot": robot_name, "api": "/api"},
    )


class Announcer:
    def __init__(self, port: int, robot_name: str):
        self._port, self._robot_name = port, robot_name
        self._zc: Optional[Zeroconf] = None
        self._info: Optional[ServiceInfo] = None

    def start(self) -> None:
        addresses = local_addresses()
        if not addresses:
            log.warning("Sin red local: el backend no se anuncia; la app tendrá que usar la dirección manual.")
            return
        self._info = service_info(self._port, self._robot_name, addresses)
        self._zc = Zeroconf(ip_version=IPVersion.V4Only)
        self._zc.register_service(self._info)
        log.info("Backend anunciado en la red como %s (%s:%d)", self._info.name, addresses[0], self._port)

    def stop(self) -> None:
        if self._zc and self._info:
            self._zc.unregister_service(self._info)
            self._zc.close()
        self._zc = self._info = None
