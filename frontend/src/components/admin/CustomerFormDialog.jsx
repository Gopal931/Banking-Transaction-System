import { useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  TextField,
  Button,
  Alert,
  Box,
  CircularProgress,
} from '@mui/material';

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const INITIAL_VALUES = {
  firstName: '',
  lastName: '',
  email: '',
  phone: '',
};

function validateCustomerFields(values) {
  const errors = {
    firstName: '',
    lastName: '',
    email: '',
    phone: '',
  };

  const firstName = values.firstName.trim();
  const lastName = values.lastName.trim();
  const email = values.email.trim();
  const phone = values.phone.trim();

  if (!firstName) {
    errors.firstName = 'First name is required.';
  } else if (firstName.length > 50) {
    errors.firstName = 'First name must not exceed 50 characters.';
  }

  if (!lastName) {
    errors.lastName = 'Last name is required.';
  } else if (lastName.length > 50) {
    errors.lastName = 'Last name must not exceed 50 characters.';
  }

  if (!email) {
    errors.email = 'Email is required.';
  } else if (email.length > 100) {
    errors.email = 'Email must not exceed 100 characters.';
  } else if (!EMAIL_REGEX.test(email)) {
    errors.email = 'Enter a valid email address.';
  }

  if (!phone) {
    errors.phone = 'Phone number is required.';
  } else if (phone.length > 20) {
    errors.phone = 'Phone number must not exceed 20 characters.';
  }

  return errors;
}

export default function CustomerFormDialog({
  open,
  mode = 'create',
  initialCustomer = null,
  onClose,
  onSubmit,
}) {
  const isEdit = mode === 'edit';

  const [values, setValues] = useState(() =>
    isEdit && initialCustomer
      ? {
          firstName: initialCustomer.firstName || '',
          lastName: initialCustomer.lastName || '',
          email: initialCustomer.email || '',
          phone: initialCustomer.phone || '',
        }
      : INITIAL_VALUES
  );
  const [fieldErrors, setFieldErrors] = useState(INITIAL_VALUES);
  const [submitError, setSubmitError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const handleFieldChange = (field) => (e) => {
    const nextValue = e.target.value;
    setValues((prev) => ({ ...prev, [field]: nextValue }));
    if (fieldErrors[field]) {
      setFieldErrors((prev) => ({ ...prev, [field]: '' }));
    }
    if (submitError) {
      setSubmitError('');
    }
  };

  const handleFormSubmit = async (e) => {
    e.preventDefault();
    if (submitting) return;

    setSubmitError('');
    const nextErrors = validateCustomerFields(values);
    setFieldErrors(nextErrors);
    if (Object.values(nextErrors).some(Boolean)) {
      return;
    }

    setSubmitting(true);
    try {
      await onSubmit({
        firstName: values.firstName.trim(),
        lastName: values.lastName.trim(),
        email: values.email.trim().toLowerCase(),
        phone: values.phone.trim(),
      });
    } catch (error) {
      const serverData = error?.response?.data;
      if (serverData?.fieldErrors && typeof serverData.fieldErrors === 'object') {
        setFieldErrors((prev) => ({
          ...prev,
          ...serverData.fieldErrors,
        }));
      }
      setSubmitError(
        serverData?.message ||
          error?.message ||
          'Unable to save customer. Please try again.'
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog
      open={open}
      onClose={submitting ? undefined : onClose}
      fullWidth
      maxWidth="sm"
    >
      <DialogTitle sx={{ fontWeight: 700 }}>
        {isEdit ? 'Edit Customer' : 'Create New Customer'}
      </DialogTitle>
      <Box component="form" onSubmit={handleFormSubmit} noValidate>
        <DialogContent dividers>
          {submitError && (
            <Alert severity="error" sx={{ mb: 2 }} role="alert">
              {submitError}
            </Alert>
          )}

          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
            <TextField
              label="First Name"
              name="firstName"
              value={values.firstName}
              onChange={handleFieldChange('firstName')}
              error={Boolean(fieldErrors.firstName)}
              helperText={fieldErrors.firstName}
              disabled={submitting}
              required
              fullWidth
              size="small"
            />
            <TextField
              label="Last Name"
              name="lastName"
              value={values.lastName}
              onChange={handleFieldChange('lastName')}
              error={Boolean(fieldErrors.lastName)}
              helperText={fieldErrors.lastName}
              disabled={submitting}
              required
              fullWidth
              size="small"
            />
          </Box>

          <TextField
            label="Email Address"
            name="email"
            type="email"
            value={values.email}
            onChange={handleFieldChange('email')}
            error={Boolean(fieldErrors.email)}
            helperText={fieldErrors.email}
            disabled={submitting}
            required
            fullWidth
            margin="normal"
            size="small"
          />

          <TextField
            label="Phone Number"
            name="phone"
            value={values.phone}
            onChange={handleFieldChange('phone')}
            error={Boolean(fieldErrors.phone)}
            helperText={fieldErrors.phone}
            disabled={submitting}
            required
            fullWidth
            margin="normal"
            size="small"
            placeholder="+1-555-0100"
          />
        </DialogContent>
        <DialogActions sx={{ px: 3, py: 2 }}>
          <Button onClick={onClose} disabled={submitting} color="inherit">
            Cancel
          </Button>
          <Button
            type="submit"
            variant="contained"
            color="secondary"
            disabled={submitting}
          >
            {submitting ? (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                <CircularProgress size={18} color="inherit" />
                <span>{isEdit ? 'Saving...' : 'Creating...'}</span>
              </Box>
            ) : isEdit ? (
              'Save Changes'
            ) : (
              'Create Customer'
            )}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}
