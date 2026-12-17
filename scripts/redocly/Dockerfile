# The image that scripts/redocly.sh runs. It holds Redocly CLI and nothing else.
# The build has the network and no project file. The check runs from this image with no network.

FROM node:26-slim@sha256:d1bc497dd8ceb2b022365a924f667bca16d1cfe64079911ede70f426a8346818
# renovate: datasource=npm depName=@redocly/cli
ARG REDOCLY_VERSION=2.90.0
RUN npm install --prefix /opt/redocly --ignore-scripts --no-audit --no-fund --loglevel=error \
        "@redocly/cli@${REDOCLY_VERSION}" \
    && npm cache clean --force
ENV PATH=/opt/redocly/node_modules/.bin:$PATH
USER node
ENTRYPOINT ["redocly"]
