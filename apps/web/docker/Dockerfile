# Nazmo Web: la app compilada para el navegador (antes: gradlew + scripts/monta-web.sh).
FROM nginxinc/nginx-unprivileged:alpine-slim
COPY --chown=nginx:nginx build/nazmo-web /usr/share/nginx/html
COPY --chown=nginx:nginx docker/settings.js.template /etc/nginx/templates/settings.js.template
COPY --chown=nginx:nginx docker/ng.conf.template /etc/nginx/templates/default.conf.template
COPY --chmod=755 docker/05-nazmo.envsh /docker-entrypoint.d/05-nazmo.envsh
# Las mismas variables que la web anterior: el compose no cambia.
ENV SERVER_URL="" AURRAL_URL="" REVISAR_URL="" NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1
EXPOSE 9180
CMD ["nginx", "-g", "daemon off;"]
