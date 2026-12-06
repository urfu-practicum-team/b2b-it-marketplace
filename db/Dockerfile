FROM postgres:17-alpine

# The init script runs only when the data directory is empty. Copying it into
# the image keeps the executable bit independent of the host filesystem, so the
# entrypoint always executes it instead of failing with "bad interpreter".
COPY init-app.sh /docker-entrypoint-initdb.d/10-init-app.sh
RUN chmod 0755 /docker-entrypoint-initdb.d/10-init-app.sh
