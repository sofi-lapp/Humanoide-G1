"""El backend se anuncia en la red local (mDNS / DNS-SD) para que la app lo encuentre sin escribir direcciones."""
import os
import socket
import time

import pytest

from habitat.announce import SERVICE_TYPE, service_info


def test_service_info_describes_the_backend():
    info = service_info(port=8000, robot_name="mujoco:depto_2_ambientes", addresses=["192.168.0.15"])
    assert info.type == SERVICE_TYPE == "_habitat._tcp.local."
    assert info.port == 8000
    assert info.properties[b"robot"] == b"mujoco:depto_2_ambientes"
    assert info.properties[b"api"] == b"/api"
    assert socket.inet_ntoa(info.addresses[0]) == "192.168.0.15"


@pytest.mark.skipif(os.environ.get("HABITAT_TEST_MDNS") != "1", reason="usa la red real; HABITAT_TEST_MDNS=1")
def test_a_browser_on_the_network_finds_the_announced_backend():
    from zeroconf import ServiceBrowser, Zeroconf
    from habitat.announce import Announcer

    found = []
    announcer = Announcer(port=8765, robot_name="test")
    announcer.start()
    zc = Zeroconf()
    try:
        class Listener:
            def add_service(self, zc_, type_, name):
                found.append(zc_.get_service_info(type_, name))

            def update_service(self, *a):
                pass

            def remove_service(self, *a):
                pass

        ServiceBrowser(zc, SERVICE_TYPE, Listener())
        for _ in range(50):
            if found:
                break
            time.sleep(0.1)
        assert found and found[0].port == 8765
    finally:
        zc.close()
        announcer.stop()
