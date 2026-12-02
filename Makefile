.PHONY: build test clean format

MAVEN ?= mvn
MODS_DIR ?= ../../mods
JAVA_FORMAT ?= $(shell command -v google-java-format || echo "$(HOME)/.local/share/nvim/mason/bin/google-java-format")

build:
	$(MAVEN) --batch-mode package
	@set -e; jar_name="$$($(MAVEN) --quiet --non-recursive help:evaluate -Dexpression=project.build.finalName -DforceStdout)"; \
		mkdir -p "$(MODS_DIR)"; \
		cp "target/$$jar_name.jar" "$(MODS_DIR)/"

test:
	$(MAVEN) --batch-mode test

format:
	find src -name '*.java' -exec "$(JAVA_FORMAT)" --aosp --replace {} +

clean:
	$(MAVEN) --batch-mode clean
