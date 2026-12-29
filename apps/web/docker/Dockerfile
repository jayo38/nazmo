# Nazmo Web: la app compilada para el navegador (antes: gradlew + scripts/monta-web.sh).
FROM nginxinc/nginx-unprivileged:alpine-slim
# El ayudante (reiniciar y actualizar la web desde Nazmo) cambia estos archivos sin ser root.
USER root
RUN apk add --no-cache python3 && mkdir -p /opt/nazmo /etc/nginx/templates && chown -R nginx:nginx /opt/nazmo /etc/nginx/templates /usr/share/nginx/html
USER nginx
COPY --chown=nginx:nginx build/nazmo-web /usr/share/nginx/html
COPY --chown=nginx:nginx docker/settings.js.template /etc/nginx/templates/settings.js.template
COPY --chown=nginx:nginx docker/ng.conf.template /etc/nginx/templates/default.conf.template
COPY --chmod=755 docker/05-nazmo.envsh /docker-entrypoint.d/05-nazmo.envsh
COPY --chmod=755 docker/90-ayudante.sh /docker-entrypoint.d/90-ayudante.sh
COPY --chown=nginx:nginx docker/ayudante.py /opt/nazmo/ayudante.py
# Las mismas variables que la web anterior: el compose no cambia.
ENV SERVER_URL="" AURRAL_URL="" REVISAR_URL="" NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1
EXPOSE 9180
CMD ["nginx", "-g", "daemon off;"]
