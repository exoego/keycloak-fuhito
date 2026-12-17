# The image that scripts/aislop.sh runs. It holds aislop and nothing else.
# The build has the network and no project file. The scan runs from this image with no network.

FROM node:26-slim@sha256:a4efc90226635fd02bc899aef20884ba9ecf4c7cd4934c4f574b354bb23cd2cd
# renovate: datasource=npm depName=aislop
ARG AISLOP_VERSION=0.24.0
RUN npm install --prefix /opt/aislop --ignore-scripts --no-audit --no-fund --loglevel=error \
        "aislop@${AISLOP_VERSION}" \
    && npm cache clean --force
ENV PATH=/opt/aislop/node_modules/.bin:$PATH
USER node
ENTRYPOINT ["aislop"]
