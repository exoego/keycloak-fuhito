# The image that scripts/redocly.sh runs. It holds Redocly CLI and nothing else.
# The build has the network and no project file. The check runs from this image with no network.

FROM node:26-slim@sha256:0266f6c9d930c7e62881a56f737231ea23fc02b0e96703da0784a09032f71389
# renovate: datasource=npm depName=@redocly/cli
ARG REDOCLY_VERSION=2.87.0
RUN npm install --prefix /opt/redocly --ignore-scripts --no-audit --no-fund --loglevel=error \
        "@redocly/cli@${REDOCLY_VERSION}" \
    && npm cache clean --force
ENV PATH=/opt/redocly/node_modules/.bin:$PATH
USER node
ENTRYPOINT ["redocly"]
