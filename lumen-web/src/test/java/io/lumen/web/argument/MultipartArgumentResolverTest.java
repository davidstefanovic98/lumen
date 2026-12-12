package io.lumen.web.argument;

import io.lumen.core.component.LightContainer;
import io.lumen.core.context.DefaultApplicationContext;
import io.lumen.web.annotation.RequestPart;
import io.lumen.web.exception.MissingRequestPartException;
import io.lumen.web.exception.MultipartResolveException;
import io.lumen.web.multipart.MultipartConfig;
import io.lumen.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Parameter;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MultipartArgumentResolverTest {

    static class UploadController {
        public void upload(@RequestPart("file") MultipartFile file) {}
    }

    private static Parameter fileParameter() throws Exception {
        return UploadController.class.getMethod("upload", MultipartFile.class).getParameters()[0];
    }

    private static HttpServletRequest multipartRequestWithoutParts() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getContentType()).thenReturn("multipart/form-data; boundary=x");
        when(request.getPart("file")).thenReturn(null);
        return request;
    }

    @Test
    void missingRequiredPart_isAClientError() throws Exception {
        LightContainer container = new DefaultApplicationContext().getLightContainer();
        container.registerExternalInstance(MultipartConfig.class, MultipartConfig.defaultConfiguration());

        assertThrows(MissingRequestPartException.class, () -> new MultipartArgumentResolver(container)
                .resolve(fileParameter(), multipartRequestWithoutParts(), mock(HttpServletResponse.class), Map.of()));
    }

    @Test
    void multipartNotConfigured_staysAServerSideDefect() throws Exception {
        LightContainer container = new DefaultApplicationContext().getLightContainer();

        MultipartResolveException ex = assertThrows(MultipartResolveException.class, () -> new MultipartArgumentResolver(container)
                .resolve(fileParameter(), multipartRequestWithoutParts(), mock(HttpServletResponse.class), Map.of()));
        assertFalse(ex instanceof MissingRequestPartException,
                "a missing MultipartConfig light is the application's defect, not the client's - it must not map to 400");
    }
}
