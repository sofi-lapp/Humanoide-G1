import os

# Los tests no anuncian el backend en la red real (mDNS); el test de anuncio lo hace a propósito.
os.environ.setdefault("HABITAT_ANNOUNCE", "0")
