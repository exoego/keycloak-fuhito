# The image that scripts/redocly.sh runs. It holds Redocly CLI and nothing else.
# The build has the network and no project file. The check runs from this image with no network.

FROM node:26-slim@sha256:0c6375bcc1ee170c22bd04e11b7c1ff9afc3bb16a865a2629308ceb4b72380ff
# renovate: datasource=npm depName=@redocly/cli
ARG REDOCLY_VERSION=2.86.0
RUN npm install --prefix /opt/redocly --ignore-scripts --no-audit --no-fund --loglevel=error \
        "@redocly/cli@${REDOCLY_VERSION}" \
    && npm cache clean --force
ENV PATH=/opt/redocly/node_modules/.bin:$PATH
USER node
ENTRYPOINT ["redocly"]
