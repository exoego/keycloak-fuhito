# The image that scripts/redocly.sh runs. It holds Redocly CLI and nothing else.
# The build has the network and no project file. The check runs from this image with no network.

FROM node:26-slim@sha256:a4efc90226635fd02bc899aef20884ba9ecf4c7cd4934c4f574b354bb23cd2cd
# renovate: datasource=npm depName=@redocly/cli
ARG REDOCLY_VERSION=2.97.0
RUN npm install --prefix /opt/redocly --ignore-scripts --no-audit --no-fund --loglevel=error \
        "@redocly/cli@${REDOCLY_VERSION}" \
    && npm cache clean --force
ENV PATH=/opt/redocly/node_modules/.bin:$PATH
USER node
ENTRYPOINT ["redocly"]
