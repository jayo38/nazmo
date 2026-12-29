#!/bin/sh
# Arranca el ayudante al lado de nginx; si se para (al actualizarse, por ejemplo), vuelve solo.
(while :; do python3 /opt/nazmo/ayudante.py || sleep 5; sleep 1; done) &
