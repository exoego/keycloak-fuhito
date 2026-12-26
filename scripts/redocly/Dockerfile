# The image that scripts/redocly.sh runs. It holds Redocly CLI and nothing else.
# The build has the network and no project file. The check runs from this image with no network.

FROM node:26-slim@sha256:a74d637856659a6f5bb7e8e815a0c9c0be1901711ae0d0279c1e8a53e8d0c27e
# renovate: datasource=npm depName=@redocly/cli
ARG REDOCLY_VERSION=2.97.0
RUN npm install --prefix /opt/redocly --ignore-scripts --no-audit --no-fund --loglevel=error \
        "@redocly/cli@${REDOCLY_VERSION}" \
    && npm cache clean --force
ENV PATH=/opt/redocly/node_modules/.bin:$PATH
USER node
ENTRYPOINT ["redocly"]
